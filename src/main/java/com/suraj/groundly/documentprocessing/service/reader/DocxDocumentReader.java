package com.suraj.groundly.documentprocessing.service.reader;

import com.suraj.groundly.documentprocessing.constants.ApplicationConstants;
import com.suraj.groundly.documentprocessing.enums.DocumentFormat;
import com.suraj.groundly.documentprocessing.exception.DocumentReadException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import org.springframework.stereotype.Component;

/**
 * Reads the body text of a Word (.docx) file. A .docx file is a zip archive, and its text is in
 * {@code word/document.xml}. The archive and that part are size-limited, and the XML is read with
 * DTDs and external entities turned off.
 */
@Component
public class DocxDocumentReader implements DocumentReader {

    static final String DOCUMENT_PART = "word/document.xml";
    static final String WORD_NAMESPACE =
            "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    static final int MAX_ENTRIES = 1_000;
    static final int MAX_DOCUMENT_PART_BYTES = 64 * 1024 * 1024;

    private static final String TEXT = "t";
    private static final String TAB = "tab";
    private static final String BREAK = "br";
    private static final String CARRIAGE_RETURN = "cr";
    private static final String PARAGRAPH = "p";

    private final XMLInputFactory xmlInputFactory = safeXmlInputFactory();

    @Override
    public Set<DocumentFormat> formats() {
        return Set.of(DocumentFormat.DOCX);
    }

    @Override
    public ReadDocument read(InputStream inputStream, DocumentReadContext context) {
        try {
            byte[] documentPart = documentPart(inputStream);
            return new ReadDocument(
                    text(documentPart),
                    List.of(),
                    Map.of(ApplicationConstants.METADATA_FORMAT, DocumentFormat.DOCX.name()));
        } catch (IOException | XMLStreamException ex) {
            throw new DocumentReadException("Unable to read Word document", ex);
        }
    }

    private byte[] documentPart(InputStream inputStream) throws IOException {
        try (var zip = new ZipInputStream(inputStream)) {
            int entries = 0;
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (++entries > MAX_ENTRIES) {
                    throw new DocumentReadException("Word document has too many parts");
                }
                if (DOCUMENT_PART.equals(entry.getName())) {
                    byte[] bytes = zip.readNBytes(MAX_DOCUMENT_PART_BYTES + 1);
                    if (bytes.length > MAX_DOCUMENT_PART_BYTES) {
                        throw new DocumentReadException("Word document text is too large");
                    }
                    return bytes;
                }
            }
        }
        throw new DocumentReadException("File is not a Word document");
    }

    private String text(byte[] documentPart) throws XMLStreamException {
        XMLStreamReader xml =
                xmlInputFactory.createXMLStreamReader(new ByteArrayInputStream(documentPart));
        var text = new StringBuilder();
        try {
            while (xml.hasNext()) {
                int event = xml.next();
                if (event == XMLStreamConstants.START_ELEMENT && isWord(xml)) {
                    appendStart(xml, text);
                } else if (event == XMLStreamConstants.END_ELEMENT
                        && isWord(xml)
                        && PARAGRAPH.equals(xml.getLocalName())) {
                    text.append('\n');
                }
            }
        } finally {
            xml.close();
        }
        return text.toString();
    }

    private static void appendStart(XMLStreamReader xml, StringBuilder text)
            throws XMLStreamException {
        switch (xml.getLocalName()) {
            case TEXT -> text.append(xml.getElementText());
            case TAB -> text.append('\t');
            case BREAK, CARRIAGE_RETURN -> text.append('\n');
            default -> {
                // Other elements only carry layout and styling.
            }
        }
    }

    private static boolean isWord(XMLStreamReader xml) {
        return WORD_NAMESPACE.equals(xml.getNamespaceURI());
    }

    private static XMLInputFactory safeXmlInputFactory() {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        return factory;
    }
}

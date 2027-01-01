package com.suraj.groundly.documentprocessing.service.reader.ocr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.suraj.groundly.documentprocessing.properties.OcrProperties;
import java.awt.Color;
import java.awt.Font;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TesseractOcrEngineTest {

    @TempDir Path folder;

    @Test
    void returnsWhatTheProgramPrints() throws IOException {
        var engine = engine(script("echo \"page text $OMP_THREAD_LIMIT\""), Duration.ofSeconds(10));

        assertThat(engine.recognise(image("x"))).isEqualTo("page text 1\n");
    }

    @Test
    void thePageImageIsKeptInAPrivateFolderThatIsRemovedAfterwards() throws IOException {
        Path seen = folder.resolve("seen.txt");
        var engine =
                engine(
                        script(
                                "echo \"$1\" > "
                                        + seen
                                        + "; stat -c %a \"$(dirname \"$1\")\" >> "
                                        + seen
                                        + "; echo ok"),
                        Duration.ofSeconds(10));

        engine.recognise(image("x"));

        var lines = Files.readAllLines(seen);
        assertThat(lines.get(1)).isEqualTo("700");
        assertThat(Path.of(lines.get(0)).getParent()).doesNotExist();
    }

    @Test
    void aFailingProgramOrAMissingProgramIsAnOcrError() throws IOException {
        var failing = engine(script("exit 3"), Duration.ofSeconds(10));
        var missing = engine(folder.resolve("no-such-program").toString(), Duration.ofSeconds(10));
        var page = image("x");

        assertThatThrownBy(() -> failing.recognise(page))
                .isInstanceOf(OcrException.class)
                .hasMessageContaining("exit code 3");
        assertThatThrownBy(() -> missing.recognise(page))
                .isInstanceOf(OcrException.class)
                .hasMessageContaining("Unable to run OCR");
    }

    @Test
    void aProgramThatRunsTooLongIsStopped() throws IOException {
        var slow = engine(script("sleep 5"), Duration.ofMillis(200));
        var page = image("x");

        assertThatThrownBy(() -> slow.recognise(page))
                .isInstanceOf(OcrException.class)
                .hasMessageContaining("longer than");
    }

    @Test
    void readsRealTextWhenTesseractIsInstalled() {
        assumeTrue(onPath("tesseract"), "Tesseract is not installed");
        var engine = engine("tesseract", Duration.ofSeconds(60));

        assertThat(engine.recognise(image("INVOICE 2045"))).contains("INVOICE 2045");
    }

    private TesseractOcrEngine engine(String command, Duration timeout) {
        var properties = new OcrProperties();
        properties.setCommand(command);
        properties.setPageTimeout(timeout);
        return new TesseractOcrEngine(properties);
    }

    private String script(String body) throws IOException {
        Path script = folder.resolve("fake-ocr-" + System.nanoTime() + ".sh");
        Files.writeString(script, "#!/bin/sh\n" + body + "\n");
        Files.setPosixFilePermissions(script, PosixFilePermissions.fromString("rwx------"));
        return script.toString();
    }

    private static BufferedImage image(String text) {
        var image = new BufferedImage(900, 200, BufferedImage.TYPE_BYTE_GRAY);
        var graphics = image.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, 900, 200);
        graphics.setColor(Color.BLACK);
        graphics.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 64));
        graphics.drawString(text, 40, 130);
        graphics.dispose();
        return image;
    }

    private static boolean onPath(String program) {
        String path = System.getenv("PATH");
        if (path == null) {
            return false;
        }
        for (String folder : path.split(java.io.File.pathSeparator)) {
            if (Files.isExecutable(Path.of(folder, program))) {
                return true;
            }
        }
        return false;
    }
}

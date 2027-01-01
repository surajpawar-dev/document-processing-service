package com.suraj.groundly.documentprocessing.service.reader.ocr;

import com.suraj.groundly.documentprocessing.properties.OcrProperties;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Component;

/**
 * Runs the Tesseract program on a page image. The image and the output go through temporary files
 * that are always deleted, the program runs without a shell, and it is stopped when it runs past
 * the page time limit.
 */
@Component
public class TesseractOcrEngine implements OcrEngine {

    private static final String IMAGE_FORMAT = "png";
    private static final String TEMP_PREFIX = "ocr-page-";
    private static final FileAttribute<Set<PosixFilePermission>> OWNER_ONLY =
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"));
    private static final String STDOUT = "stdout";
    private static final String LANGUAGE_FLAG = "-l";
    private static final String DPI_FLAG = "--dpi";
    private static final String THREAD_LIMIT_VARIABLE = "OMP_THREAD_LIMIT";

    private final OcrProperties properties;

    public TesseractOcrEngine(OcrProperties properties) {
        this.properties = properties;
    }

    @Override
    public String recognise(BufferedImage image) {
        Path workDir = null;
        try {
            // Each page gets its own directory that only this service's user can read.
            workDir = Files.createTempDirectory(TEMP_PREFIX, OWNER_ONLY);
            var imageFile = workDir.resolve("page." + IMAGE_FORMAT);
            var outputFile = workDir.resolve("page.txt");
            ImageIO.write(image, IMAGE_FORMAT, imageFile.toFile());
            return run(imageFile, outputFile);
        } catch (IOException ex) {
            throw new OcrException("Unable to run OCR", ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new OcrException("OCR was interrupted", ex);
        } finally {
            deleteQuietly(workDir);
        }
    }

    private String run(Path imageFile, Path outputFile) throws IOException, InterruptedException {
        var command =
                List.of(
                        properties.getCommand(),
                        imageFile.toString(),
                        STDOUT,
                        LANGUAGE_FLAG,
                        properties.getLanguage(),
                        DPI_FLAG,
                        Integer.toString(properties.getDpi()));
        var builder =
                new ProcessBuilder(command)
                        .redirectOutput(outputFile.toFile())
                        .redirectError(ProcessBuilder.Redirect.DISCARD);
        // Pages are already read on several worker threads, so each run uses one thread.
        builder.environment().put(THREAD_LIMIT_VARIABLE, "1");
        Process process = builder.start();
        if (!process.waitFor(properties.getPageTimeout().toMillis(), TimeUnit.MILLISECONDS)) {
            process.destroyForcibly();
            throw new OcrException("OCR took longer than " + properties.getPageTimeout());
        }
        if (process.exitValue() != 0) {
            throw new OcrException("OCR failed with exit code " + process.exitValue());
        }
        return Files.readString(outputFile, StandardCharsets.UTF_8);
    }

    private static void deleteQuietly(Path workDir) {
        if (workDir == null) {
            return;
        }
        try (var files = Files.list(workDir)) {
            files.forEach(TesseractOcrEngine::deleteFile);
        } catch (IOException ignored) {
            // A leftover temporary file is not worth failing the page for.
        }
        deleteFile(workDir);
    }

    private static void deleteFile(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // A leftover temporary file is not worth failing the page for.
        }
    }
}

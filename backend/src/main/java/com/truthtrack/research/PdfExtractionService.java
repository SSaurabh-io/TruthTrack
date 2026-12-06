package com.truthtrack.research;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PdfExtractionService {

    private static final Logger log = LoggerFactory.getLogger(PdfExtractionService.class);

    private static final long MAX_FILE_BYTES = 25L * 1024 * 1024; // 25 MB
    private static final int MAX_PAGES = 100;
    private static final int MAX_OCR_PAGES = 30;
    private static final float OCR_DPI = 300f;
    private static final long OCR_TIMEOUT_SECONDS = 25L;
    private static final int MIN_TEXT_LENGTH = 40;

    private final String tesseractBinary = resolveTesseractBinary();

    public ExtractedPdf extract(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Please upload a non-empty PDF file.");
        }

        if (file.getSize() > MAX_FILE_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "PDF file exceeds the 25 MB limit.");
        }

        String originalName = file.getOriginalFilename();
        String filename = (originalName == null || originalName.isBlank())
                ? "uploaded-document.pdf"
                : originalName.trim();

        if (!filename.toLowerCase().endsWith(".pdf")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only .pdf files are supported.");
        }

        try {
            byte[] bytes = file.getBytes();
            try (PDDocument document = Loader.loadPDF(bytes)) {
                int totalPages = document.getNumberOfPages();
                int pagesToRead = Math.min(totalPages, MAX_PAGES);
                PDFTextStripper stripper = new PDFTextStripper();
                PDFRenderer renderer = new PDFRenderer(document);

                List<PagePassage> passages = new ArrayList<>();
                StringBuilder fullText = new StringBuilder();
                int ocrPagesUsed = 0;

                for (int page = 1; page <= pagesToRead; page++) {
                    stripper.setStartPage(page);
                    stripper.setEndPage(page);
                    String pageText = stripper.getText(document);
                    String cleaned = cleanText(pageText);

                    if (cleaned.length() < MIN_TEXT_LENGTH && ocrPagesUsed < MAX_OCR_PAGES && tesseractBinary != null) {
                        String ocrText = runOcrOnPage(renderer, page - 1);
                        String cleanedOcr = cleanText(ocrText);
                        if (cleanedOcr.length() > cleaned.length()) {
                            cleaned = cleanedOcr;
                        }
                        ocrPagesUsed++;
                    }

                    if (cleaned.length() < MIN_TEXT_LENGTH) {
                        continue;
                    }

                    fullText.append(cleaned).append("\n");

                    int chunkSize = 900;
                    int passageIndex = 0;
                    for (int start = 0; start < cleaned.length() && passageIndex < 3; start += chunkSize) {
                        int end = Math.min(cleaned.length(), start + chunkSize);
                        String chunk = cleaned.substring(start, end).trim();
                        if (chunk.length() >= MIN_TEXT_LENGTH) {
                            passages.add(new PagePassage(page, passageIndex, chunk));
                            passageIndex++;
                        }
                    }
                }

                if (passages.isEmpty()) {
                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "No readable text was found in this PDF (checked embedded text and OCR)."
                    );
                }

                return new ExtractedPdf(filename, totalPages, fullText.toString(), passages);
            }
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unable to read PDF file: " + ex.getMessage());
        }
    }

    private String runOcrOnPage(PDFRenderer renderer, int zeroBasedPageIndex) {
        Path tempImage = null;
        try {
            BufferedImage image = renderer.renderImageWithDPI(zeroBasedPageIndex, OCR_DPI, ImageType.GRAY);
            tempImage = Files.createTempFile("truthtrack-ocr-", ".png");
            ImageIO.write(image, "png", tempImage.toFile());

            ProcessBuilder pb = new ProcessBuilder(
                    tesseractBinary,
                    tempImage.toAbsolutePath().toString(),
                    "stdout",
                    "--oem", "3",
                    "--psm", "6",
                    "-l", "eng",
                    "--dpi", "300"
            );
            pb.redirectError(ProcessBuilder.Redirect.DISCARD);

            Process process = pb.start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            boolean finished = process.waitFor(OCR_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                log.warn("Tesseract OCR timed out on page {}", zeroBasedPageIndex + 1);
                return "";
            }
            if (process.exitValue() != 0) {
                log.warn("Tesseract OCR exited with code {} on page {}", process.exitValue(), zeroBasedPageIndex + 1);
                return "";
            }
            return output;
        } catch (Exception ex) {
            log.warn("OCR failed on page {}: {}", zeroBasedPageIndex + 1, ex.getMessage());
            return "";
        } finally {
            if (tempImage != null) {
                try {
                    Files.deleteIfExists(tempImage);
                } catch (IOException ignored) {
                    // ignore temp file cleanup error
                }
            }
        }
    }

    private static String cleanText(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        return text.replaceAll("\\s+", " ").trim();
    }

    private static String resolveTesseractBinary() {
        String envPath = System.getenv("TESSERACT_PATH");
        if (envPath != null && !envPath.isBlank() && Files.isExecutable(Path.of(envPath))) {
            return envPath;
        }
        List<String> candidates = List.of(
                "/opt/homebrew/bin/tesseract",
                "/usr/local/bin/tesseract",
                "/usr/bin/tesseract"
        );
        for (String candidate : candidates) {
            if (Files.isExecutable(Path.of(candidate))) {
                return candidate;
            }
        }
        return null;
    }

    public record ExtractedPdf(
            String filename,
            int totalPages,
            String fullText,
            List<PagePassage> passages
    ) {
    }

    public record PagePassage(
            int pageNumber,
            int passageIndex,
            String text
    ) {
    }
}

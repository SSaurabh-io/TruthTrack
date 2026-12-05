package com.truthtrack.research;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PdfExtractionService {

    private static final long MAX_FILE_BYTES = 10L * 1024 * 1024; // 10 MB
    private static final int MAX_PAGES = 20;

    public ExtractedPdf extract(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Please upload a non-empty PDF file.");
        }

        if (file.getSize() > MAX_FILE_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "PDF file exceeds the 10 MB limit.");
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

                List<PagePassage> passages = new ArrayList<>();
                StringBuilder fullText = new StringBuilder();

                for (int page = 1; page <= pagesToRead; page++) {
                    stripper.setStartPage(page);
                    stripper.setEndPage(page);
                    String pageText = stripper.getText(document);
                    if (pageText == null || pageText.isBlank()) {
                        continue;
                    }

                    String cleaned = pageText.replaceAll("\\s+", " ").trim();
                    if (cleaned.length() < 40) {
                        continue;
                    }

                    fullText.append(cleaned).append("\n");

                    int chunkSize = 900;
                    int passageIndex = 0;
                    for (int start = 0; start < cleaned.length() && passageIndex < 2; start += chunkSize) {
                        int end = Math.min(cleaned.length(), start + chunkSize);
                        String chunk = cleaned.substring(start, end).trim();
                        if (chunk.length() >= 40) {
                            passages.add(new PagePassage(page, passageIndex, chunk));
                            passageIndex++;
                        }
                    }
                }

                if (passages.isEmpty()) {
                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "No selectable text was found in this PDF. Scanned image PDFs (OCR) are not supported yet."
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

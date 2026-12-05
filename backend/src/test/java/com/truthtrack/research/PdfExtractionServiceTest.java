package com.truthtrack.research;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

class PdfExtractionServiceTest {

    private final PdfExtractionService service = new PdfExtractionService();

    @Test
    void extractsPassagesWithPageNumbersFromMultiPagePdf() throws Exception {
        byte[] pdfBytes = createTwoPagePdf(
                "Page one states that SolarGrid Energy was founded in 2019 in Bengaluru and operates 14 solar microgrids.",
                "Page two states that an independent audit found rural microgrids required a 19 percent state subsidy."
        );

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "sample-report.pdf",
                "application/pdf",
                pdfBytes
        );

        PdfExtractionService.ExtractedPdf extracted = service.extract(file);

        assertEquals("sample-report.pdf", extracted.filename());
        assertEquals(2, extracted.totalPages());
        assertEquals(2, extracted.passages().size());
        assertEquals(1, extracted.passages().get(0).pageNumber());
        assertEquals(2, extracted.passages().get(1).pageNumber());
        assertTrue(extracted.passages().get(0).text().contains("SolarGrid Energy"));
        assertTrue(extracted.passages().get(1).text().contains("19 percent state subsidy"));
    }

    @Test
    void rejectsNonPdfFiles() {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "notes.txt",
                "text/plain",
                "plain text content".getBytes()
        );

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service.extract(file)
        );
        assertEquals(400, ex.getStatusCode().value());
    }

    @Test
    void rejectsEmptyPdfUpload() {
        MockMultipartFile empty = new MockMultipartFile(
                "file",
                "empty.pdf",
                "application/pdf",
                new byte[0]
        );

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service.extract(empty)
        );
        assertEquals(400, ex.getStatusCode().value());
    }

    private byte[] createTwoPagePdf(String pageOneText, String pageTwoText) throws Exception {
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            addPageWithText(document, pageOneText);
            addPageWithText(document, pageTwoText);
            document.save(out);
            return out.toByteArray();
        }
    }

    private void addPageWithText(PDDocument document, String text) throws Exception {
        PDPage page = new PDPage();
        document.addPage(page);
        try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
            stream.beginText();
            stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
            stream.newLineAtOffset(50, 700);
            stream.showText(text);
            stream.endText();
        }
    }
}

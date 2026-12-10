package com.hmbrandt.job_management_service.service.report;

import com.hmbrandt.job_management_service.exception.ReportGenerationException;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.multipdf.PDFMergerUtility;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

/**
 * Une varios PDF ya generados en un solo documento, en el orden recibido (PDFBox, todo en memoria).
 * Cada documento conserva sus páginas tal cual: encabezado, pie y numeración "Page X of Y" propios.
 */
@Component
public class PdfMerger {

    /**
     * @param documents PDFs a unir (al menos uno)
     * @param title     título del documento resultante (metadatos del PDF)
     * @throws ReportGenerationException si algún documento no es un PDF válido o la unión falla
     */
    public byte[] merge(List<byte[]> documents, String title) {
        if (documents == null || documents.isEmpty()) {
            throw new IllegalArgumentException("At least one document is required");
        }
        PDFMergerUtility merger = new PDFMergerUtility();
        documents.forEach(document -> merger.addSource(new RandomAccessReadBuffer(document)));

        PDDocumentInformation information = new PDDocumentInformation();
        information.setTitle(title);
        merger.setDestinationDocumentInformation(information);

        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            merger.setDestinationStream(output);
            merger.mergeDocuments(IOUtils.createMemoryOnlyStreamCache());
            return output.toByteArray();
        } catch (IOException | RuntimeException ex) {
            throw new ReportGenerationException("Could not merge " + documents.size() + " PDF documents", ex);
        }
    }
}

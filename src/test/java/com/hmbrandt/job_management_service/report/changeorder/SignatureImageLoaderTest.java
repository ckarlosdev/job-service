package com.hmbrandt.job_management_service.report.changeorder;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

class SignatureImageLoaderTest {

    @TempDir
    Path root;

    private Path uploadDir;
    private SignatureImageLoader loader;

    @BeforeEach
    void setUp() throws IOException {
        uploadDir = Files.createDirectories(root.resolve("signatures"));
        loader = new SignatureImageLoader(uploadDir.toString());
    }

    @Test
    void loadsPngStoredUnderUploadDirAsDataUri() throws IOException {
        byte[] png = ChangeOrderReportSamples.png();
        Files.write(uploadDir.resolve("abc.png"), png);

        assertThat(loader.loadAsDataUri("/uploads/signatures/abc.png"))
                .contains("data:image/png;base64," + Base64.getEncoder().encodeToString(png));
    }

    @Test
    void returnsEmptyWhenFileDoesNotExist() {
        assertThat(loader.loadAsDataUri("/uploads/signatures/missing.png")).isEmpty();
    }

    @Test
    void returnsEmptyForNullOrBlankPath() {
        assertThat(loader.loadAsDataUri(null)).isEmpty();
        assertThat(loader.loadAsDataUri("  ")).isEmpty();
    }

    @Test
    void rejectsPathsOutsideUploadDir() throws IOException {
        Files.write(root.resolve("secret.png"), ChangeOrderReportSamples.png());

        assertThat(loader.loadAsDataUri("/uploads/signatures/../secret.png")).isEmpty();
        assertThat(loader.loadAsDataUri(root.resolve("secret.png").toString())).isEmpty();
    }

    @Test
    void rejectsFilesThatAreNotPng() throws IOException {
        Files.writeString(uploadDir.resolve("fake.png"), "<svg onload=alert(1)/>");

        assertThat(loader.loadAsDataUri("/uploads/signatures/fake.png")).isEmpty();
    }

    @Test
    void rejectsFilesLargerThanLimit() throws IOException {
        byte[] png = ChangeOrderReportSamples.png();
        byte[] large = new byte[(int) SignatureImageLoader.MAX_SIGNATURE_BYTES + 1];
        System.arraycopy(png, 0, large, 0, png.length);
        Files.write(uploadDir.resolve("large.png"), large);

        assertThat(loader.loadAsDataUri("/uploads/signatures/large.png")).isEmpty();
    }
}

package com.osintlab.tools.files;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.osintlab.support.ProcessRunner;
import com.osintlab.support.UploadStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** gps-test.jpg is a 64x48 image with GPS 48.8584 N, 2.2945 E (Eiffel Tower) and Make "TestCam". */
class MetadataToolTest {

    /** Same default as MetadataTool, relative to the project folder. Absent on CI. */
    private static final Path LOCAL_EXIFTOOL = Path.of("../.tools/exiftool/exiftool.exe");

    @TempDir
    Path temp;

    private UploadStore.Upload testPhoto() throws Exception {
        Path copy = temp.resolve("upload.jpg");
        try (InputStream in = getClass().getResourceAsStream("/gps-test.jpg")) {
            Files.copy(in, copy);
        }
        return new UploadStore.Upload("id", "gps-test.jpg", Files.size(copy), copy, Instant.now());
    }

    private Map<?, ?> run(String exiftool, UploadStore.Upload photo) throws Exception {
        MetadataTool tool = new MetadataTool(new ProcessRunner(temp.toString()), new ObjectMapper(), exiftool);
        return (Map<?, ?>) tool.runFile(photo);
    }

    private static void assertEiffelTower(Map<?, ?> result) {
        Map<?, ?> gps = (Map<?, ?>) result.get("gps");
        assertThat((Double) gps.get("latitude")).isCloseTo(48.8584, within(1e-4));
        assertThat((Double) gps.get("longitude")).isCloseTo(2.2945, within(1e-4));
        assertThat((String) gps.get("openStreetMap")).contains("mlat=48.8584");
    }

    @Test
    void builtInReaderFindsGpsAndHashes() throws Exception {
        UploadStore.Upload photo = testPhoto();
        Map<?, ?> result = run(temp.resolve("no-exiftool").toString(), photo);

        assertThat((String) result.get("reader")).startsWith("built-in");
        assertEiffelTower(result);
        String sha256 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(photo.path())));
        assertThat(((Map<?, ?>) result.get("hashes")).get("SHA-256")).isEqualTo(sha256);
        assertThat(result.toString()).contains("TestCam");
    }

    @Test
    void exifToolFindsGps() throws Exception {
        assumeTrue(Files.isRegularFile(LOCAL_EXIFTOOL), "ExifTool not installed next to the project");
        Map<?, ?> result = run(LOCAL_EXIFTOOL.toString(), testPhoto());

        assertThat(result.get("reader")).isEqualTo("ExifTool");
        assertEiffelTower(result);
    }
}

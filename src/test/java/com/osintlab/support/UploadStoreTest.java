package com.osintlab.support;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UploadStoreTest {

    @TempDir
    Path temp;

    private UploadStore store(long maxTotalMb, long keepMinutes) throws Exception {
        return new UploadStore(temp.toString(), maxTotalMb, keepMinutes);
    }

    private static MockMultipartFile file(String name, int bytes) {
        return new MockMultipartFile("file", name, "application/octet-stream", new byte[bytes]);
    }

    @Test
    void savesUnderARandomFolderAndKeepsOnlyASafeExtension() throws Exception {
        UploadStore store = store(100, 30);

        UploadStore.Upload photo = store.save(file("Holiday.JPG", 10));
        UploadStore.Upload evil = store.save(file("..\\..\\evil.exe;rm -rf", 10));

        Path uploads = temp.toAbsolutePath().normalize().resolve("uploads");
        assertThat(photo.path()).startsWith(uploads).hasFileName("upload.jpg");
        assertThat(evil.path()).startsWith(uploads).hasFileName("upload.bin");
        assertThat(evil.name()).isEqualTo("evil.exe;rm -rf");
        assertThat(store.get(photo.id()).size()).isEqualTo(10);
    }

    @Test
    void deleteRemovesTheFile() throws Exception {
        UploadStore store = store(100, 30);
        UploadStore.Upload u = store.save(file("a.png", 10));

        store.delete(u.id());

        assertThat(u.path().getParent()).doesNotExist();
        assertThatThrownBy(() -> store.get(u.id())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void expiredUploadsAreGone() throws Exception {
        UploadStore store = store(100, 0);
        UploadStore.Upload u = store.save(file("a.png", 10));
        Thread.sleep(5);

        assertThatThrownBy(() -> store.get(u.id())).hasMessageContaining("expired");
        assertThat(u.path()).doesNotExist();
    }

    @Test
    void oldestUploadsAreDeletedWhenOverTheCap() throws Exception {
        UploadStore store = store(1, 30); // 1 MB
        UploadStore.Upload first = store.save(file("a.bin", 600_000));
        Thread.sleep(5);
        UploadStore.Upload second = store.save(file("b.bin", 600_000));

        assertThat(first.path()).doesNotExist();
        assertThat(store.get(second.id()).path()).exists();
    }

    @Test
    void leftoversFromAPreviousRunAreRemoved() throws Exception {
        Path leftover = Files.createDirectories(temp.resolve("uploads").resolve("old-id"));
        Files.writeString(leftover.resolve("upload.jpg"), "x");

        store(100, 30);

        assertThat(leftover).doesNotExist();
    }
}

package com.osintlab.tools;

import com.osintlab.support.UploadStore;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ToolExecutorTest {

    /** Echoes the target and counts how often it really ran. */
    private static class CountingTool implements OsintTool {
        final AtomicInteger runs = new AtomicInteger();
        private final String id;
        private final Duration ttl;

        CountingTool(String id, Duration ttl) {
            this.id = id;
            this.ttl = ttl;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public Object run(String target) {
            runs.incrementAndGet();
            return target;
        }

        @Override
        public Duration cacheTtl() {
            return ttl;
        }
    }

    @Test
    void repeatedRunsComeFromTheCache() throws Exception {
        CountingTool tool = new CountingTool("dns", Duration.ofHours(1));
        ToolExecutor executor = new ToolExecutor(new ToolRegistry(List.of(tool)));

        ToolExecutor.Result first = executor.run("dns", "example.com", false);
        ToolExecutor.Result second = executor.run("dns", " example.com ", false);

        assertThat(tool.runs).hasValue(1);
        assertThat(first.cachedAt()).isNull();
        assertThat(second.cachedAt()).isNotNull();
        assertThat(second.value()).isEqualTo("example.com");
    }

    @Test
    void refreshSkipsTheCache() throws Exception {
        CountingTool tool = new CountingTool("dns", Duration.ofHours(1));
        ToolExecutor executor = new ToolExecutor(new ToolRegistry(List.of(tool)));

        executor.run("dns", "example.com", false);
        executor.run("dns", "example.com", true);

        assertThat(tool.runs).hasValue(2);
    }

    @Test
    void urlsDifferingOnlyInCaseAreSeparateTargets() throws Exception {
        CountingTool tool = new CountingTool("http", Duration.ofHours(1));
        ToolExecutor executor = new ToolExecutor(new ToolRegistry(List.of(tool)));

        executor.run("http", "https://example.com/Page", false);
        Object other = executor.run("http", "https://example.com/page", false).value();

        assertThat(tool.runs).hasValue(2);
        assertThat(other).isEqualTo("https://example.com/page");
    }

    @Test
    void zeroTtlIsNeverCached() throws Exception {
        CountingTool tool = new CountingTool("dorks", Duration.ZERO);
        ToolExecutor executor = new ToolExecutor(new ToolRegistry(List.of(tool)));

        executor.run("dorks", "example.com", false);
        executor.run("dorks", "example.com", false);

        assertThat(tool.runs).hasValue(2);
    }

    @Test
    void unknownToolsAndWrongToolTypesAreRejected() {
        CountingTool tool = new CountingTool("dns", Duration.ofHours(1));
        ToolExecutor executor = new ToolExecutor(new ToolRegistry(List.of(tool)));
        UploadStore.Upload upload = new UploadStore.Upload("id", "a.jpg", 1, Path.of("a.jpg"), Instant.now());

        assertThatThrownBy(() -> executor.run("nope", "example.com", false)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> executor.runFile("dns", upload)).hasMessageContaining("does not accept file uploads");
    }
}

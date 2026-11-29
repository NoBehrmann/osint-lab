package com.osintlab;

import com.osintlab.tools.OsintTool;
import com.osintlab.tools.ToolInfo;
import com.osintlab.tools.ToolRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Starts the whole app (without a real server) and checks the wiring. Needs no network. */
@SpringBootTest(properties = "osintlab.temp-dir=target/test-tmp")
@AutoConfigureMockMvc
class OsintLabApplicationTest {

    @Autowired
    ToolRegistry registry;

    @Autowired
    List<OsintTool> tools;

    @Autowired
    MockMvc mvc;

    @Test
    void everyCatalogEntryHasAToolAndEveryToolIsInTheCatalog() {
        List<String> catalog = registry.all().stream().map(ToolInfo::id).toList();

        assertThat(registry.all()).allSatisfy(t -> assertThat(t.ready()).as(t.id()).isTrue());
        assertThat(tools).extracting(OsintTool::id).containsExactlyInAnyOrderElementsOf(catalog);
    }

    @Test
    void healthAndToolList() throws Exception {
        mvc.perform(get("/api/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ok"));
        mvc.perform(get("/api/tools")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(tools.size()));
    }

    @Test
    void badInputIsA400NotAToolRun() throws Exception {
        mvc.perform(post("/api/run/dns").param("target", "--help"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").exists());
        mvc.perform(post("/api/run/nope").param("target", "example.com")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/file/exif").param("id", "missing")).andExpect(status().isBadRequest());
    }

    @Test
    void crossSiteRequestsAreBlocked() throws Exception {
        mvc.perform(post("/api/run/dorks").param("target", "example.com").header("Sec-Fetch-Site", "cross-site"))
                .andExpect(status().isForbidden());
    }

    @Test
    void offlineToolRuns() throws Exception {
        mvc.perform(post("/api/run/dorks").param("target", "example.com").header("Sec-Fetch-Site", "same-origin"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.dorks").isNotEmpty());
    }
}

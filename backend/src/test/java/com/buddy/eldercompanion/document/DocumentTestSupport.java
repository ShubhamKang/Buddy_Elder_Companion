package com.buddy.eldercompanion.document;

import com.buddy.eldercompanion.AbstractIntegrationTest;
import com.buddy.eldercompanion.storage.InMemoryFileStorage;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Shared helpers for the buddy document tests: users, tokens, sample files and uploads. */
@AutoConfigureMockMvc
public abstract class DocumentTestSupport extends AbstractIntegrationTest {

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected InMemoryFileStorage storage;

    // ---- sample files (only the leading bytes matter: the server identifies files by content) ----

    protected static byte[] jpeg() {
        return withHeader(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0}, 64);
    }

    protected static byte[] png() {
        return withHeader(new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}, 64);
    }

    protected static byte[] pdf() {
        return withHeader("%PDF-1.4\n".getBytes(), 64);
    }

    private static byte[] withHeader(byte[] header, int total) {
        byte[] bytes = Arrays.copyOf(header, total);
        Arrays.fill(bytes, header.length, total, (byte) 7);
        return bytes;
    }

    // ---- users ----

    protected String register(String role, String fullName) throws Exception {
        String body = """
                {"email":"%s","password":"Password123","fullName":"%s","role":"%s"}
                """.formatted(role.toLowerCase() + "-" + UUID.randomUUID() + "@example.com", fullName, role);
        String resp = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(resp).get("accessToken").asText();
    }

    protected String loginAdmin() throws Exception {
        String resp = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@buddy.local\",\"password\":\"Admin@12345\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(resp).get("accessToken").asText();
    }

    protected String userId(String token) throws Exception {
        String resp = mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(resp).get("id").asText();
    }

    // ---- uploads ----

    protected ResultActions upload(String token, String type, String label, String filename, byte[] bytes) throws Exception {
        MockMultipartHttpServletRequestBuilder request = multipart("/api/v1/buddies/me/documents")
                .file(new MockMultipartFile("file", filename, "application/octet-stream", bytes));
        request.param("type", type);
        if (label != null) {
            request.param("label", label);
        }
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return mockMvc.perform(request);
    }

    protected String uploadOk(String token, String type, String label, String filename, byte[] bytes) throws Exception {
        String resp = upload(token, type, label, filename, bytes)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(resp).get("id").asText();
    }

    /** Storage keys that belong to one buddy. */
    protected Set<String> keysOf(String buddyId) {
        return storage.keys().stream().filter(k -> k.startsWith("buddies/" + buddyId + "/")).collect(Collectors.toSet());
    }
}

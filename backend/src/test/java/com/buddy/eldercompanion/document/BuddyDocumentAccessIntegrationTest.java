package com.buddy.eldercompanion.document;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Who may read which file, how it is cached, and what is written to the audit log. */
class BuddyDocumentAccessIntegrationTest extends DocumentTestSupport {

    private String auth(String token) {
        return "Bearer " + token;
    }

    private String photoUrl(String buddyId) {
        return "/api/v1/buddies/" + buddyId + "/photo";
    }

    private String contentUrl(String documentId) {
        return "/api/v1/documents/" + documentId + "/content";
    }

    private int auditEntriesFor(String adminToken, String documentId) throws Exception {
        String body = mockMvc.perform(get("/api/v1/admin/audit-log").param("size", "500")
                        .header("Authorization", auth(adminToken)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        int count = 0;
        for (var entry : objectMapper.readTree(body).get("content")) {
            if ("BUDDY_DOCUMENT_VIEWED".equals(entry.get("action").asText())
                    && documentId.equals(entry.get("targetId").asText())) {
                count++;
            }
        }
        return count;
    }

    // ---- photo ----

    @Test
    void anySignedInUserCanSeeABuddyPhotoAndItIsCachedPrivately() throws Exception {
        String buddy = register("BUDDY", "Ravi Buddy");
        String elder = register("ELDER", "Asha Elder");
        uploadOk(buddy, "PHOTO", null, "me.png", png());

        MvcResult result = mockMvc.perform(get(photoUrl(userId(buddy))).header("Authorization", auth(elder)))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/png"))
                .andExpect(header().string("Cache-Control", containsString("private")))
                .andExpect(header().string("Cache-Control", containsString("max-age=300")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andReturn();
        assertThat(result.getResponse().getContentAsByteArray()).isEqualTo(png());
    }

    @Test
    void thePhotoEndpointServesTheLatestPhoto() throws Exception {
        String buddy = register("BUDDY", "Ravi Buddy");
        uploadOk(buddy, "PHOTO", null, "one.jpg", jpeg());
        uploadOk(buddy, "PHOTO", null, "two.png", png());

        MvcResult result = mockMvc.perform(get(photoUrl(userId(buddy))).header("Authorization", auth(buddy)))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/png"))
                .andReturn();
        assertThat(result.getResponse().getContentAsByteArray()).isEqualTo(png());
    }

    @Test
    void thereIsNoPhotoToShowForABuddyWithoutOne() throws Exception {
        String elder = register("ELDER", "Asha Elder");
        String buddy = register("BUDDY", "Ravi Buddy");
        String idProofOnly = register("BUDDY", "Id Only");
        uploadOk(idProofOnly, "ID_PROOF", "Aadhaar card", "id.png", png());

        mockMvc.perform(get(photoUrl(userId(buddy))).header("Authorization", auth(elder)))
                .andExpect(status().isNotFound());
        // The photo endpoint must never fall back to an ID document.
        mockMvc.perform(get(photoUrl(userId(idProofOnly))).header("Authorization", auth(elder)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get(photoUrl("00000000-0000-0000-0000-000000000000")).header("Authorization", auth(elder)))
                .andExpect(status().isNotFound());
    }

    @Test
    void aSignedOutVisitorCannotSeePhotos() throws Exception {
        String buddy = register("BUDDY", "Ravi Buddy");
        uploadOk(buddy, "PHOTO", null, "me.jpg", jpeg());

        mockMvc.perform(get(photoUrl(userId(buddy)))).andExpect(status().isUnauthorized());
    }

    // ---- documents ----

    @Test
    void theOwnerCanReadTheirIdProofAndItIsNeverCached() throws Exception {
        String buddy = register("BUDDY", "Ravi Buddy");
        String id = uploadOk(buddy, "ID_PROOF", "Aadhaar card", "aadhaar.pdf", pdf());

        MvcResult result = mockMvc.perform(get(contentUrl(id)).header("Authorization", auth(buddy)))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/pdf"))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(header().string("Cache-Control", containsString("private")))
                .andExpect(header().string("Content-Disposition", "inline; filename=\"document\""))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andReturn();
        assertThat(result.getResponse().getContentAsByteArray()).isEqualTo(pdf());
    }

    @Test
    void anAdminCanReadADocumentAndTheViewIsAudited() throws Exception {
        String admin = loginAdmin();
        String buddy = register("BUDDY", "Ravi Buddy");
        String idProof = uploadOk(buddy, "ID_PROOF", "Aadhaar card", "id.png", png());
        String supporting = uploadOk(buddy, "SUPPORTING", "Police verification", "p.pdf", pdf());

        mockMvc.perform(get(contentUrl(idProof)).header("Authorization", auth(admin)))
                .andExpect(status().isOk());
        mockMvc.perform(get(contentUrl(supporting)).header("Authorization", auth(admin)))
                .andExpect(status().isOk());

        assertThat(auditEntriesFor(admin, idProof)).isEqualTo(1);
        assertThat(auditEntriesFor(admin, supporting)).isEqualTo(1);
        mockMvc.perform(get("/api/v1/admin/audit-log").param("size", "500").header("Authorization", auth(admin)))
                .andExpect(jsonPath("$.content[?(@.targetId=='" + idProof + "')].targetType", hasItem("BUDDY_DOCUMENT")));
    }

    @Test
    void ownersViewingTheirOwnFilesAndAdminsViewingPhotosAreNotAudited() throws Exception {
        String admin = loginAdmin();
        String buddy = register("BUDDY", "Ravi Buddy");
        String photo = uploadOk(buddy, "PHOTO", null, "me.jpg", jpeg());
        String idProof = uploadOk(buddy, "ID_PROOF", null, "id.png", png());

        mockMvc.perform(get(contentUrl(idProof)).header("Authorization", auth(buddy))).andExpect(status().isOk());
        mockMvc.perform(get(contentUrl(photo)).header("Authorization", auth(admin))).andExpect(status().isOk());

        assertThat(auditEntriesFor(admin, idProof)).isZero();
        assertThat(auditEntriesFor(admin, photo)).isZero();
    }

    @Test
    void nobodyElseCanReadADocument() throws Exception {
        String admin = loginAdmin();
        String owner = register("BUDDY", "Ravi Buddy");
        String otherBuddy = register("BUDDY", "Other Buddy");
        String elder = register("ELDER", "Asha Elder");
        String id = uploadOk(owner, "ID_PROOF", "Aadhaar card", "id.png", png());

        // Hidden: another buddy and an elder cannot tell the file exists.
        mockMvc.perform(get(contentUrl(id)).header("Authorization", auth(otherBuddy))).andExpect(status().isNotFound());
        mockMvc.perform(get(contentUrl(id)).header("Authorization", auth(elder))).andExpect(status().isNotFound());
        mockMvc.perform(get(contentUrl(id))).andExpect(status().isUnauthorized());
        mockMvc.perform(get(contentUrl("00000000-0000-0000-0000-000000000000")).header("Authorization", auth(admin)))
                .andExpect(status().isNotFound());
        // Refused reads leave no audit entry.
        assertThat(auditEntriesFor(admin, id)).isZero();
    }

    @Test
    void aMissingStoredFileIsReportedAsNotFoundNotAServerError() throws Exception {
        String buddy = register("BUDDY", "Ravi Buddy");
        String id = uploadOk(buddy, "ID_PROOF", null, "id.png", png());
        storage.keys().forEach(storage::delete);

        mockMvc.perform(get(contentUrl(id)).header("Authorization", auth(buddy))).andExpect(status().isNotFound());
        mockMvc.perform(get(contentUrl(id)).header("Authorization", auth(buddy)))
                .andExpect(jsonPath("$.message", not(containsString("buddies/"))));
    }
}

package com.buddy.eldercompanion.document;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** How uploaded evidence changes who can be approved, and what the admin sees. */
class BuddyVerificationRulesIntegrationTest extends DocumentTestSupport {

    private String auth(String token) {
        return "Bearer " + token;
    }

    private void createProfile(String buddyToken) throws Exception {
        mockMvc.perform(put("/api/v1/profiles/buddy/me").header("Authorization", auth(buddyToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bio\":\"b\",\"skills\":\"cooking\",\"hourlyRate\":120.00,\"yearsExperience\":3,\"available\":true}"))
                .andExpect(status().isOk());
    }

    private ResultActions decide(String admin, String buddyId, boolean approve) throws Exception {
        return mockMvc.perform(post("/api/v1/admin/verifications/" + buddyId).header("Authorization", auth(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"approve\":" + approve + ",\"note\":\"checked\"}"));
    }

    private String statusOf(String buddyToken) throws Exception {
        String body = mockMvc.perform(get("/api/v1/profiles/buddy/me").header("Authorization", auth(buddyToken)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("verificationStatus").asText();
    }

    private String approvedBuddy(String admin) throws Exception {
        String buddy = register("BUDDY", "Ravi Buddy");
        createProfile(buddy);
        uploadOk(buddy, "PHOTO", null, "me.jpg", jpeg());
        uploadOk(buddy, "ID_PROOF", "Aadhaar card", "id.png", png());
        decide(admin, userId(buddy), true).andExpect(status().isOk());
        return buddy;
    }

    // ---- the approval gate ----

    @Test
    void aBuddyCannotBeApprovedWithoutBothAPhotoAndAnIdProof() throws Exception {
        String admin = loginAdmin();
        String buddy = register("BUDDY", "Ravi Buddy");
        String buddyId = userId(buddy);
        createProfile(buddy);

        decide(admin, buddyId, true).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Photo and ID proof are required before approval"));

        uploadOk(buddy, "PHOTO", null, "me.jpg", jpeg());
        decide(admin, buddyId, true).andExpect(status().isConflict());

        uploadOk(buddy, "SUPPORTING", "Certificate", "c.pdf", pdf());
        decide(admin, buddyId, true).andExpect(status().isConflict());
        org.assertj.core.api.Assertions.assertThat(statusOf(buddy)).isEqualTo("PENDING");

        uploadOk(buddy, "ID_PROOF", "Aadhaar card", "id.png", png());
        decide(admin, buddyId, true).andExpect(status().isOk())
                .andExpect(jsonPath("$.verificationStatus").value("APPROVED"));
    }

    @Test
    void aBuddyWithOnlyAnIdProofCannotBeApprovedEither() throws Exception {
        String admin = loginAdmin();
        String buddy = register("BUDDY", "Ravi Buddy");
        createProfile(buddy);
        uploadOk(buddy, "ID_PROOF", "Aadhaar card", "id.png", png());

        decide(admin, userId(buddy), true).andExpect(status().isConflict());
    }

    @Test
    void rejectingNeverNeedsDocuments() throws Exception {
        String admin = loginAdmin();
        String buddy = register("BUDDY", "Ravi Buddy");
        createProfile(buddy);

        decide(admin, userId(buddy), false).andExpect(status().isOk())
                .andExpect(jsonPath("$.verificationStatus").value("REJECTED"));
    }

    // ---- what the admin sees ----

    @Test
    void theAdminSeesEachPendingBuddysDocumentsWithoutStorageDetails() throws Exception {
        String admin = loginAdmin();
        String buddy = register("BUDDY", "Ravi Buddy");
        String buddyId = userId(buddy);
        createProfile(buddy);
        uploadOk(buddy, "PHOTO", null, "me.jpg", jpeg());
        uploadOk(buddy, "ID_PROOF", "Aadhaar card", "id.png", png());
        uploadOk(buddy, "SUPPORTING", "Police verification", "p.pdf", pdf());

        String path = "$.content[?(@.userId=='" + buddyId + "')]";
        mockMvc.perform(get("/api/v1/admin/verifications/pending").param("size", "500")
                        .header("Authorization", auth(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath(path + ".documents[*].type", containsInAnyOrder("PHOTO", "ID_PROOF", "SUPPORTING")))
                .andExpect(jsonPath(path + ".documents[*].label", hasItem("Police verification")))
                .andExpect(jsonPath(path + ".documents[*].storageKey").doesNotExist());
    }

    @Test
    void theDecisionResponseAlsoListsTheDocuments() throws Exception {
        String admin = loginAdmin();
        String buddy = register("BUDDY", "Ravi Buddy");
        createProfile(buddy);
        uploadOk(buddy, "PHOTO", null, "me.jpg", jpeg());
        uploadOk(buddy, "ID_PROOF", null, "id.png", png());

        decide(admin, userId(buddy), true).andExpect(status().isOk())
                .andExpect(jsonPath("$.documents.length()").value(2));
    }

    // ---- status changes caused by uploads ----

    @Test
    void uploadingAfterARejectionPutsTheBuddyBackInTheQueue() throws Exception {
        String admin = loginAdmin();
        String buddy = register("BUDDY", "Ravi Buddy");
        String buddyId = userId(buddy);
        createProfile(buddy);
        decide(admin, buddyId, false).andExpect(status().isOk());
        org.assertj.core.api.Assertions.assertThat(statusOf(buddy)).isEqualTo("REJECTED");

        uploadOk(buddy, "PHOTO", null, "me.jpg", jpeg());

        org.assertj.core.api.Assertions.assertThat(statusOf(buddy)).isEqualTo("PENDING");
        mockMvc.perform(get("/api/v1/admin/verifications/pending").param("size", "500")
                        .header("Authorization", auth(admin)))
                .andExpect(jsonPath("$.content[*].userId", hasItem(buddyId)));
    }

    @Test
    void replacingTheIdProofOfAnApprovedBuddyRequiresAnotherReview() throws Exception {
        String admin = loginAdmin();
        String buddy = approvedBuddy(admin);

        uploadOk(buddy, "ID_PROOF", "Driving licence", "dl.jpg", jpeg());

        org.assertj.core.api.Assertions.assertThat(statusOf(buddy)).isEqualTo("PENDING");
    }

    @Test
    void otherUploadsLeaveAnApprovedBuddyApproved() throws Exception {
        String admin = loginAdmin();
        String buddy = approvedBuddy(admin);

        uploadOk(buddy, "PHOTO", null, "new.png", png());
        uploadOk(buddy, "SUPPORTING", "First aid certificate", "fa.pdf", pdf());

        org.assertj.core.api.Assertions.assertThat(statusOf(buddy)).isEqualTo("APPROVED");
    }

    @Test
    void aBuddyWhoIsStillPendingStaysPendingAfterUploading() throws Exception {
        String buddy = register("BUDDY", "Ravi Buddy");
        createProfile(buddy);

        uploadOk(buddy, "ID_PROOF", null, "id.png", png());

        org.assertj.core.api.Assertions.assertThat(statusOf(buddy)).isEqualTo("PENDING");
    }
}

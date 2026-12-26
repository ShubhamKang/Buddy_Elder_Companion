package com.buddy.eldercompanion.document;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BuddyDocumentUploadIntegrationTest extends DocumentTestSupport {

    private String auth(String token) {
        return "Bearer " + token;
    }

    // ---- what is accepted ----

    @Test
    void aBuddyCanUploadAPhoto() throws Exception {
        String buddy = register("BUDDY", "Ravi Buddy");

        upload(buddy, "PHOTO", null, "me.jpg", jpeg())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("PHOTO"))
                .andExpect(jsonPath("$.contentType").value("image/jpeg"))
                .andExpect(jsonPath("$.sizeBytes").value(64))
                .andExpect(jsonPath("$.id").isNotEmpty());

        assertThat(keysOf(userId(buddy))).hasSize(1);
    }

    @Test
    void anIdProofCanBeAPdfWithALabel() throws Exception {
        String buddy = register("BUDDY", "Ravi Buddy");

        upload(buddy, "ID_PROOF", "Aadhaar card", "aadhaar.pdf", pdf())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("ID_PROOF"))
                .andExpect(jsonPath("$.label").value("Aadhaar card"))
                .andExpect(jsonPath("$.contentType").value("application/pdf"));
    }

    @Test
    void theFileTypeComesFromTheContentNotTheName() throws Exception {
        String buddy = register("BUDDY", "Ravi Buddy");

        // A PDF named .jpg is stored as a PDF.
        upload(buddy, "SUPPORTING", "Certificate", "certificate.jpg", pdf())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contentType").value("application/pdf"));
    }

    @Test
    void storedObjectsDoNotRevealTheFileName() throws Exception {
        String buddy = register("BUDDY", "Ravi Buddy");
        upload(buddy, "ID_PROOF", null, "my-aadhaar-1234.png", png()).andExpect(status().isCreated());

        assertThat(keysOf(userId(buddy))).allMatch(k -> !k.contains("aadhaar") && !k.contains(".png"));
    }

    // ---- what is refused ----

    @Test
    void aPdfCannotBeAProfilePhoto() throws Exception {
        String buddy = register("BUDDY", "Ravi Buddy");

        upload(buddy, "PHOTO", null, "me.pdf", pdf()).andExpect(status().isBadRequest());
        assertThat(keysOf(userId(buddy))).isEmpty();
    }

    @Test
    void filesThatAreNotJpegPngOrPdfAreRefusedWhateverTheyAreCalled() throws Exception {
        String buddy = register("BUDDY", "Ravi Buddy");

        upload(buddy, "SUPPORTING", null, "script.png", "<html><script>alert(1)</script></html>".getBytes())
                .andExpect(status().isBadRequest());
        assertThat(keysOf(userId(buddy))).isEmpty();
    }

    @Test
    void anEmptyFileIsRefused() throws Exception {
        String buddy = register("BUDDY", "Ravi Buddy");

        upload(buddy, "PHOTO", null, "empty.jpg", new byte[0]).andExpect(status().isBadRequest());
    }

    @Test
    void aFileOverFiveMegabytesIsRefusedWithPayloadTooLarge() throws Exception {
        String buddy = register("BUDDY", "Ravi Buddy");
        byte[] big = new byte[5 * 1024 * 1024 + 1];
        System.arraycopy(jpeg(), 0, big, 0, 4);

        upload(buddy, "PHOTO", null, "big.jpg", big).andExpect(status().isPayloadTooLarge());
        assertThat(keysOf(userId(buddy))).isEmpty();
    }

    @Test
    void anUnknownTypeOrTooLongALabelIsRefused() throws Exception {
        String buddy = register("BUDDY", "Ravi Buddy");

        upload(buddy, "PASSPORT", null, "a.jpg", jpeg()).andExpect(status().isBadRequest());
        upload(buddy, "SUPPORTING", "x".repeat(101), "a.jpg", jpeg()).andExpect(status().isBadRequest());
    }

    @Test
    void onlyBuddiesCanUpload() throws Exception {
        String elder = register("ELDER", "Asha Elder");

        upload(elder, "PHOTO", null, "me.jpg", jpeg()).andExpect(status().isForbidden());
        upload(null, "PHOTO", null, "me.jpg", jpeg()).andExpect(status().isUnauthorized());
    }

    // ---- replacing, limits, listing, deleting ----

    @Test
    void uploadingANewPhotoReplacesTheOldOneAndRemovesItsFile() throws Exception {
        String buddy = register("BUDDY", "Ravi Buddy");
        String buddyId = userId(buddy);
        String first = uploadOk(buddy, "PHOTO", null, "one.jpg", jpeg());

        String second = uploadOk(buddy, "PHOTO", null, "two.png", png());

        assertThat(second).isEqualTo(first); // same slot, new content
        assertThat(keysOf(buddyId)).hasSize(1);
        mockMvc.perform(get("/api/v1/buddies/me/documents").header("Authorization", auth(buddy)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].contentType").value("image/png"));
    }

    @Test
    void aBuddyCanKeepAtMostFiveSupportingDocuments() throws Exception {
        String buddy = register("BUDDY", "Ravi Buddy");
        for (int i = 0; i < 5; i++) {
            uploadOk(buddy, "SUPPORTING", "Document " + i, "d" + i + ".pdf", pdf());
        }

        upload(buddy, "SUPPORTING", "One too many", "d6.pdf", pdf()).andExpect(status().isConflict());
        assertThat(keysOf(userId(buddy))).hasSize(5);
    }

    @Test
    void aBuddySeesOnlyTheirOwnDocuments() throws Exception {
        String buddy = register("BUDDY", "Ravi Buddy");
        String other = register("BUDDY", "Other Buddy");
        uploadOk(buddy, "PHOTO", null, "me.jpg", jpeg());
        uploadOk(other, "ID_PROOF", "PAN card", "pan.png", png());

        mockMvc.perform(get("/api/v1/buddies/me/documents").header("Authorization", auth(buddy)))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].type").value("PHOTO"));
    }

    @Test
    void aSupportingDocumentCanBeDeletedAndItsFileIsRemoved() throws Exception {
        String buddy = register("BUDDY", "Ravi Buddy");
        String id = uploadOk(buddy, "SUPPORTING", "Certificate", "c.pdf", pdf());

        mockMvc.perform(delete("/api/v1/buddies/me/documents/" + id).header("Authorization", auth(buddy)))
                .andExpect(status().isNoContent());

        assertThat(keysOf(userId(buddy))).isEmpty();
        mockMvc.perform(get("/api/v1/buddies/me/documents").header("Authorization", auth(buddy)))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void photoAndIdProofAreReplacedNotDeleted() throws Exception {
        String buddy = register("BUDDY", "Ravi Buddy");
        String photo = uploadOk(buddy, "PHOTO", null, "me.jpg", jpeg());
        String idProof = uploadOk(buddy, "ID_PROOF", null, "id.png", png());

        mockMvc.perform(delete("/api/v1/buddies/me/documents/" + photo).header("Authorization", auth(buddy)))
                .andExpect(status().isConflict());
        mockMvc.perform(delete("/api/v1/buddies/me/documents/" + idProof).header("Authorization", auth(buddy)))
                .andExpect(status().isConflict());
        assertThat(keysOf(userId(buddy))).hasSize(2);
    }

    @Test
    void aBuddyCannotDeleteSomeoneElsesDocument() throws Exception {
        String owner = register("BUDDY", "Ravi Buddy");
        String intruder = register("BUDDY", "Other Buddy");
        String id = uploadOk(owner, "SUPPORTING", "Certificate", "c.pdf", pdf());

        mockMvc.perform(delete("/api/v1/buddies/me/documents/" + id).header("Authorization", auth(intruder)))
                .andExpect(status().isNotFound());
        assertThat(keysOf(userId(owner))).hasSize(1);
    }
}

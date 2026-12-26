package com.buddy.eldercompanion.email;

import com.buddy.eldercompanion.care.CareService;
import com.buddy.eldercompanion.document.DocumentTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Which events queue an email, to whom, and what it says. */
class EmailContentIntegrationTest extends DocumentTestSupport {

    @Autowired
    private EmailMessageRepository emails;

    @Autowired
    private CareService careService;

    private String auth(String token) {
        return "Bearer " + token;
    }

    private String emailOf(String token) throws Exception {
        String body = mockMvc.perform(get("/api/v1/auth/me").header("Authorization", auth(token)))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("email").asText();
    }

    private List<EmailMessage> queuedFor(String address) {
        return emails.findAll().stream().filter(m -> m.getRecipientEmail().equals(address)).toList();
    }

    private EmailMessage onlyEmailFor(String address) {
        List<EmailMessage> found = queuedFor(address);
        assertThat(found).hasSize(1);
        return found.get(0);
    }

    private String registerWithPhone(String role, String fullName, String phone) throws Exception {
        String body = """
                {"email":"%s","password":"Password123","fullName":"%s","phone":"%s","role":"%s"}
                """.formatted(role.toLowerCase() + "-" + UUID.randomUUID() + "@example.com", fullName, phone, role);
        String resp = mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(resp).get("accessToken").asText();
    }

    private ResultActions addContact(String elder, String json) throws Exception {
        return mockMvc.perform(post("/api/v1/sos/contacts").header("Authorization", auth(elder))
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private void createBuddyProfile(String buddy) throws Exception {
        mockMvc.perform(put("/api/v1/profiles/buddy/me").header("Authorization", auth(buddy))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bio\":\"b\",\"skills\":\"cooking\",\"hourlyRate\":100,\"yearsExperience\":2,\"available\":true}"))
                .andExpect(status().isOk());
    }

    private void decide(String admin, String buddyId, boolean approve, String note) throws Exception {
        mockMvc.perform(post("/api/v1/admin/verifications/" + buddyId).header("Authorization", auth(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of("approve", approve, "note", note))))
                .andExpect(status().isOk());
    }

    // ---- verification ----

    @Test
    void anApprovedBuddyIsEmailedWithALinkToTheirDashboard() throws Exception {
        String admin = loginAdmin();
        String buddy = register("BUDDY", "Ravi Kumar");
        createBuddyProfile(buddy);
        uploadOk(buddy, "PHOTO", null, "me.jpg", jpeg());
        uploadOk(buddy, "ID_PROOF", "Aadhaar card", "id.png", png());

        decide(admin, userId(buddy), true, "Documents look good");

        EmailMessage m = onlyEmailFor(emailOf(buddy));
        assertThat(m.getCategory()).isEqualTo(EmailCategory.VERIFICATION);
        assertThat(m.getRecipientName()).isEqualTo("Ravi Kumar");
        assertThat(m.getSubject()).isEqualTo("Your Buddy profile is approved");
        assertThat(m.getBody())
                .contains("Hi Ravi Kumar,")
                .contains("You can now accept requests from elders.")
                .contains("Note from the admin: Documents look good")
                .contains("http://localhost:3000/buddy-dashboard");
    }

    @Test
    void aRejectedBuddyIsEmailedTheAdminsNoteAndWhereToUploadNewDocuments() throws Exception {
        String admin = loginAdmin();
        String buddy = register("BUDDY", "Ravi Kumar");
        createBuddyProfile(buddy);

        decide(admin, userId(buddy), false, "The ID photo is blurry");

        EmailMessage m = onlyEmailFor(emailOf(buddy));
        assertThat(m.getSubject()).isEqualTo("Your Buddy profile was not approved");
        assertThat(m.getBody())
                .contains("Note from the admin: The ID photo is blurry")
                .contains("http://localhost:3000/buddy/documents");
    }

    @Test
    void aDecisionWithoutANoteLeavesTheNoteLineOut() throws Exception {
        String admin = loginAdmin();
        String buddy = register("BUDDY", "Ravi Kumar");
        createBuddyProfile(buddy);

        decide(admin, userId(buddy), false, "");

        assertThat(onlyEmailFor(emailOf(buddy)).getBody()).doesNotContain("Note from the admin");
    }

    // ---- care ----

    @Test
    void aMedicationReminderIsEmailedToTheElderWithItsTimeInIndia() throws Exception {
        String elder = register("ELDER", "Asha Rao");
        mockMvc.perform(post("/api/v1/care/reminders").header("Authorization", auth(elder))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"MEDICATION\",\"message\":\"Take the blood pressure tablet\",\"remindAt\":\"2026-01-05T03:30:00Z\"}"))
                .andExpect(status().isCreated());

        careService.sweep();

        EmailMessage m = onlyEmailFor(emailOf(elder));
        assertThat(m.getCategory()).isEqualTo(EmailCategory.CARE_REMINDER);
        assertThat(m.getSubject()).isEqualTo("Medication reminder");
        assertThat(m.getBody())
                .contains("Take the blood pressure tablet")
                .contains("5 Jan 2026, 9:00 AM IST")
                .contains("http://localhost:3000/care");
    }

    @Test
    void theScheduledSweepQueuesTheReminderEmailAndMarksTheReminderSent() throws Exception {
        // The scheduler calls scheduledSweep(), not sweep(); this must run in a transaction too.
        String elder = register("ELDER", "Asha Rao");
        mockMvc.perform(post("/api/v1/care/reminders").header("Authorization", auth(elder))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"MEDICATION\",\"message\":\"Evening tablet\",\"remindAt\":\"2026-01-05T03:30:00Z\"}"))
                .andExpect(status().isCreated());

        careService.scheduledSweep();
        careService.scheduledSweep();

        assertThat(onlyEmailFor(emailOf(elder)).getSubject()).isEqualTo("Medication reminder");
        mockMvc.perform(get("/api/v1/care/reminders").header("Authorization", auth(elder)))
                .andExpect(jsonPath("$.content[0].sent").value(true));
        mockMvc.perform(get("/api/v1/notifications").header("Authorization", auth(elder)))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void anAppointmentReminderSaysItIsAnAppointment() throws Exception {
        String elder = register("ELDER", "Asha Rao");
        mockMvc.perform(post("/api/v1/care/reminders").header("Authorization", auth(elder))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"APPOINTMENT\",\"message\":\"Eye check-up at City Hospital\",\"remindAt\":\"2026-01-05T03:30:00Z\"}"))
                .andExpect(status().isCreated());

        careService.sweep();

        EmailMessage m = onlyEmailFor(emailOf(elder));
        assertThat(m.getSubject()).isEqualTo("Appointment reminder");
        assertThat(m.getBody()).contains("Eye check-up at City Hospital");
    }

    @Test
    void aCarePlanThatIsDueIsEmailedToTheElder() throws Exception {
        String elder = register("ELDER", "Asha Rao");
        mockMvc.perform(post("/api/v1/care/plans").header("Authorization", auth(elder))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Physiotherapy visit\",\"cadence\":\"WEEKLY\",\"firstRunAt\":\"2026-01-05T03:30:00Z\"}"))
                .andExpect(status().isCreated());

        careService.sweep();

        List<EmailMessage> found = queuedFor(emailOf(elder));
        assertThat(found).isNotEmpty();
        assertThat(found).allSatisfy(m -> {
            assertThat(m.getSubject()).isEqualTo("Care plan due: Physiotherapy visit");
            assertThat(m.getCategory()).isEqualTo(EmailCategory.CARE_REMINDER);
        });
    }

    // ---- SOS ----

    @Test
    void anSosIsEmailedToAdminsAndToContactsWithAnEmailAddress() throws Exception {
        String elder = registerWithPhone("ELDER", "Asha Rao", "+919876543210");
        String daughter = "meera-" + UUID.randomUUID() + "@example.com";
        addContact(elder, "{\"name\":\"Meera\",\"phone\":\"+911111111111\",\"relationship\":\"Daughter\",\"email\":\"" + daughter + "\"}")
                .andExpect(status().isCreated());
        addContact(elder, "{\"name\":\"Neighbour\",\"phone\":\"+912222222222\",\"relationship\":\"Neighbour\"}")
                .andExpect(status().isCreated());

        String resp = mockMvc.perform(post("/api/v1/sos/alerts").header("Authorization", auth(elder))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\":18.5204,\"longitude\":73.8567,\"note\":\"Fell in the bathroom\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID alertId = UUID.fromString(objectMapper.readTree(resp).get("id").asText());

        List<EmailMessage> forAlert = emails.findByRelatedIdOrderByCreatedAtAsc(alertId);
        assertThat(forAlert).extracting(EmailMessage::getRecipientEmail).containsExactlyInAnyOrder(daughter, "admin@buddy.local");
        assertThat(forAlert).allSatisfy(m -> {
            assertThat(m.getCategory()).isEqualTo(EmailCategory.SOS);
            assertThat(m.getSubject()).isEqualTo("SOS from Asha Rao");
            assertThat(m.getBody())
                    .contains("Asha Rao has raised an SOS")
                    .contains("https://maps.google.com/?q=18.5204,73.8567")
                    .contains("Fell in the bathroom")
                    .contains("+919876543210")
                    .contains("112");
        });
        EmailMessage toDaughter = forAlert.stream().filter(m -> m.getRecipientEmail().equals(daughter)).findFirst().orElseThrow();
        assertThat(toDaughter.getRecipientName()).isEqualTo("Meera");
        assertThat(toDaughter.getBody()).contains("added you as an emergency contact");
    }

    @Test
    void anSosWithoutALocationIsStillSentAndSaysSo() throws Exception {
        String elder = register("ELDER", "Asha Rao");
        String contact = "son-" + UUID.randomUUID() + "@example.com";
        addContact(elder, "{\"name\":\"Arjun\",\"phone\":\"+913333333333\",\"email\":\"" + contact + "\"}")
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/sos/alerts").header("Authorization", auth(elder))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isCreated());

        EmailMessage m = onlyEmailFor(contact);
        assertThat(m.getBody()).contains("Location: not available").doesNotContain("maps.google.com");
    }

    // ---- emergency contact email ----

    @Test
    void aContactsEmailIsOptionalAndIsReturned() throws Exception {
        String elder = register("ELDER", "Asha Rao");

        addContact(elder, "{\"name\":\"Meera\",\"phone\":\"+911111111111\",\"email\":\"meera@example.com\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("meera@example.com"));
        addContact(elder, "{\"name\":\"Neighbour\",\"phone\":\"+912222222222\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").doesNotExist());
    }

    @Test
    void anInvalidContactEmailIsRefused() throws Exception {
        String elder = register("ELDER", "Asha Rao");

        addContact(elder, "{\"name\":\"Meera\",\"phone\":\"+911111111111\",\"email\":\"not-an-email\"}")
                .andExpect(status().isBadRequest());
        addContact(elder, "{\"name\":\"Meera\",\"phone\":\"+911111111111\",\"email\":\"meera@example.com\\nBcc: x@evil.test\"}")
                .andExpect(status().isBadRequest());
    }

    // ---- what does not send email ----

    @Test
    void bookingEventsSendNoEmail() throws Exception {
        String elder = register("ELDER", "Asha Rao");
        String buddy = register("BUDDY", "Ravi Kumar");
        String resp = mockMvc.perform(post("/api/v1/bookings").header("Authorization", auth(elder))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"INSTANT\",\"city\":\"Pune\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String bookingId = objectMapper.readTree(resp).get("id").asText();

        mockMvc.perform(post("/api/v1/bookings/" + bookingId + "/accept").header("Authorization", auth(buddy)))
                .andExpect(status().isOk());

        assertThat(queuedFor(emailOf(elder))).isEmpty();
        assertThat(queuedFor(emailOf(buddy))).isEmpty();
    }
}

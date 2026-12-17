package com.buddy.eldercompanion.booking;

import com.buddy.eldercompanion.AbstractIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** An elder can address a booking to one buddy; only that buddy sees and answers it. */
@AutoConfigureMockMvc
class DirectedBookingIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    // ---- helpers ----

    private String register(String email, String role, String fullName) throws Exception {
        String body = """
                {"email":"%s","password":"Password123","fullName":"%s","role":"%s"}
                """.formatted(email, fullName, role);
        String resp = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(resp).get("accessToken").asText();
    }

    private String uniqueEmail(String prefix) {
        return prefix + "-" + UUID.randomUUID() + "@example.com";
    }

    private String userId(String token) throws Exception {
        String resp = mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(resp).get("id").asText();
    }

    private void setAvailability(String buddyToken, boolean available) throws Exception {
        mockMvc.perform(put("/api/v1/profiles/buddy/me").header("Authorization", "Bearer " + buddyToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"available\":" + available + "}"))
                .andExpect(status().isOk());
    }

    private ResultActions createDirected(String elderToken, String buddyId) throws Exception {
        String body = """
                {"type":"INSTANT","serviceNotes":"Pick up my medicines","addressLine":"1 Main St","city":"Pune",
                 "requestedBuddyId":"%s"}
                """.formatted(buddyId);
        return mockMvc.perform(post("/api/v1/bookings").header("Authorization", "Bearer " + elderToken)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String idOf(ResultActions result) throws Exception {
        JsonNode json = objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
        return json.get("id").asText();
    }

    // ---- create ----

    @Test
    void directedBookingRecordsTheRequestedBuddy() throws Exception {
        String elder = register(uniqueEmail("elder"), "ELDER", "Asha Elder");
        String buddy = register(uniqueEmail("buddy"), "BUDDY", "Ravi Buddy");
        setAvailability(buddy, true);
        String buddyId = userId(buddy);

        createDirected(elder, buddyId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("REQUESTED"))
                .andExpect(jsonPath("$.requestedBuddyId").value(buddyId))
                .andExpect(jsonPath("$.requestedBuddyName").value("Ravi Buddy"))
                .andExpect(jsonPath("$.buddyId").doesNotExist());
    }

    @Test
    void unknownBuddyIsRejected() throws Exception {
        String elder = register(uniqueEmail("elder"), "ELDER", "Asha Elder");

        createDirected(elder, UUID.randomUUID().toString())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Buddy not found"));
    }

    @Test
    void anElderCannotBeTheRequestedBuddy() throws Exception {
        String elder = register(uniqueEmail("elder"), "ELDER", "Asha Elder");
        String otherElder = register(uniqueEmail("elder"), "ELDER", "Other Elder");

        createDirected(elder, userId(otherElder))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Buddy not found"));
        createDirected(elder, userId(elder))
                .andExpect(status().isNotFound());
    }

    @Test
    void anUnavailableBuddyIsRejected() throws Exception {
        String elder = register(uniqueEmail("elder"), "ELDER", "Asha Elder");
        String away = register(uniqueEmail("buddy"), "BUDDY", "Away Buddy");
        setAvailability(away, false);
        String noProfile = register(uniqueEmail("buddy"), "BUDDY", "New Buddy");

        createDirected(elder, userId(away))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("That buddy is not available right now"));
        createDirected(elder, userId(noProfile))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("That buddy is not available right now"));
    }

    @Test
    void theRequestedBuddyIsNotified() throws Exception {
        String elder = register(uniqueEmail("elder"), "ELDER", "Asha Elder");
        String buddy = register(uniqueEmail("buddy"), "BUDDY", "Ravi Buddy");
        setAvailability(buddy, true);
        createDirected(elder, userId(buddy)).andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/notifications").header("Authorization", "Bearer " + buddy))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].type").value("BOOKING_REQUESTED"))
                .andExpect(jsonPath("$.content[0].title").value("New request for you"));
        // The elder is not notified of their own request.
        mockMvc.perform(get("/api/v1/notifications").header("Authorization", "Bearer " + elder))
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    // ---- visibility and access ----

    private String createUndirected(String elderToken) throws Exception {
        String resp = mockMvc.perform(post("/api/v1/bookings").header("Authorization", "Bearer " + elderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"INSTANT\",\"city\":\"Pune\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(resp).get("id").asText();
    }

    private ResultActions openList(String buddyToken) throws Exception {
        return mockMvc.perform(get("/api/v1/bookings/open").param("size", "500")
                .header("Authorization", "Bearer " + buddyToken));
    }

    @Test
    void onlyTheRequestedBuddySeesTheRequestInTheOpenList() throws Exception {
        String elder = register(uniqueEmail("elder"), "ELDER", "Asha Elder");
        String target = register(uniqueEmail("buddy"), "BUDDY", "Target Buddy");
        String other = register(uniqueEmail("buddy"), "BUDDY", "Other Buddy");
        setAvailability(target, true);
        String directedId = idOf(createDirected(elder, userId(target)).andExpect(status().isCreated()));
        String openId = createUndirected(elder);

        openList(target).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", org.hamcrest.Matchers.hasItems(directedId, openId)));
        openList(other).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", org.hamcrest.Matchers.hasItem(openId)))
                .andExpect(jsonPath("$.content[*].id", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem(directedId))));
    }

    @Test
    void anotherBuddyCannotAcceptRejectOrReadADirectedRequest() throws Exception {
        String elder = register(uniqueEmail("elder"), "ELDER", "Asha Elder");
        String target = register(uniqueEmail("buddy"), "BUDDY", "Target Buddy");
        String other = register(uniqueEmail("buddy"), "BUDDY", "Other Buddy");
        setAvailability(target, true);
        String id = idOf(createDirected(elder, userId(target)).andExpect(status().isCreated()));

        mockMvc.perform(post("/api/v1/bookings/" + id + "/accept").header("Authorization", "Bearer " + other))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/bookings/" + id + "/reject").header("Authorization", "Bearer " + other))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/bookings/" + id).header("Authorization", "Bearer " + other))
                .andExpect(status().isNotFound());

        // The request is untouched by the failed attempts.
        mockMvc.perform(get("/api/v1/bookings/" + id).header("Authorization", "Bearer " + elder))
                .andExpect(jsonPath("$.status").value("REQUESTED"));
    }

    @Test
    void theRequestedBuddyCanReadAndAcceptTheRequest() throws Exception {
        String elder = register(uniqueEmail("elder"), "ELDER", "Asha Elder");
        String target = register(uniqueEmail("buddy"), "BUDDY", "Target Buddy");
        setAvailability(target, true);
        String buddyId = userId(target);
        String id = idOf(createDirected(elder, buddyId).andExpect(status().isCreated()));

        mockMvc.perform(get("/api/v1/bookings/" + id).header("Authorization", "Bearer " + target))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requestedBuddyId").value(buddyId));
        mockMvc.perform(post("/api/v1/bookings/" + id + "/accept").header("Authorization", "Bearer " + target))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.buddyId").value(buddyId));
    }

    // ---- decline and open to all ----

    private ResultActions openToAll(String elderToken, String bookingId) throws Exception {
        return mockMvc.perform(post("/api/v1/bookings/" + bookingId + "/open-to-all")
                .header("Authorization", "Bearer " + elderToken));
    }

    private void decline(String buddyToken, String bookingId) throws Exception {
        mockMvc.perform(post("/api/v1/bookings/" + bookingId + "/reject").header("Authorization", "Bearer " + buddyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
    }

    @Test
    void decliningADirectedRequestNotifiesTheElder() throws Exception {
        String elder = register(uniqueEmail("elder"), "ELDER", "Asha Elder");
        String target = register(uniqueEmail("buddy"), "BUDDY", "Ravi Buddy");
        setAvailability(target, true);
        String id = idOf(createDirected(elder, userId(target)).andExpect(status().isCreated()));

        decline(target, id);

        mockMvc.perform(get("/api/v1/notifications").header("Authorization", "Bearer " + elder))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].type").value("BOOKING_DECLINED"))
                .andExpect(jsonPath("$.content[0].title").value("Ravi Buddy declined your request"));
    }

    @Test
    void decliningAnOpenRequestHidesItOnlyFromThatBuddy() throws Exception {
        String elder = register(uniqueEmail("elder"), "ELDER", "Asha Elder");
        String decliner = register(uniqueEmail("buddy"), "BUDDY", "Decliner Buddy");
        String other = register(uniqueEmail("buddy"), "BUDDY", "Other Buddy");
        String id = createUndirected(elder);

        mockMvc.perform(post("/api/v1/bookings/" + id + "/reject").header("Authorization", "Bearer " + decliner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REQUESTED"));

        openList(decliner).andExpect(jsonPath("$.content[*].id",
                org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem(id))));
        openList(other).andExpect(jsonPath("$.content[*].id", org.hamcrest.Matchers.hasItem(id)));

        // The request is still alive for everyone else, and the elder is not told about a decline.
        mockMvc.perform(post("/api/v1/bookings/" + id + "/accept").header("Authorization", "Bearer " + other))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"));
        mockMvc.perform(get("/api/v1/notifications").header("Authorization", "Bearer " + elder))
                .andExpect(jsonPath("$.content[*].type", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("BOOKING_DECLINED"))));
    }

    @Test
    void decliningAnOpenRequestTwiceIsHarmless() throws Exception {
        String elder = register(uniqueEmail("elder"), "ELDER", "Asha Elder");
        String buddy = register(uniqueEmail("buddy"), "BUDDY", "Any Buddy");
        String id = createUndirected(elder);

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/api/v1/bookings/" + id + "/reject").header("Authorization", "Bearer " + buddy))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void anOpenRequestThatEveryoneDeclinedStaysWithTheElder() throws Exception {
        String elder = register(uniqueEmail("elder"), "ELDER", "Asha Elder");
        String first = register(uniqueEmail("buddy"), "BUDDY", "First Buddy");
        String second = register(uniqueEmail("buddy"), "BUDDY", "Second Buddy");
        String id = createUndirected(elder);

        for (String buddy : new String[] {first, second}) {
            mockMvc.perform(post("/api/v1/bookings/" + id + "/reject").header("Authorization", "Bearer " + buddy))
                    .andExpect(status().isOk());
        }

        // Still waiting, so the elder can cancel it; nothing was rejected on their behalf.
        mockMvc.perform(get("/api/v1/bookings/" + id).header("Authorization", "Bearer " + elder))
                .andExpect(jsonPath("$.status").value("REQUESTED"));
    }

    @Test
    void anAcceptedRequestCannotBeDeclinedByAnotherBuddy() throws Exception {
        String elder = register(uniqueEmail("elder"), "ELDER", "Asha Elder");
        String taker = register(uniqueEmail("buddy"), "BUDDY", "Taker Buddy");
        String late = register(uniqueEmail("buddy"), "BUDDY", "Late Buddy");
        String id = createUndirected(elder);
        mockMvc.perform(post("/api/v1/bookings/" + id + "/accept").header("Authorization", "Bearer " + taker))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/bookings/" + id + "/reject").header("Authorization", "Bearer " + late))
                .andExpect(status().isConflict());
        mockMvc.perform(get("/api/v1/bookings/" + id).header("Authorization", "Bearer " + elder))
                .andExpect(jsonPath("$.status").value("ACCEPTED"));
    }

    @Test
    void openToAllAfterADeclineCreatesAnOpenCopy() throws Exception {
        String elder = register(uniqueEmail("elder"), "ELDER", "Asha Elder");
        String target = register(uniqueEmail("buddy"), "BUDDY", "Target Buddy");
        String other = register(uniqueEmail("buddy"), "BUDDY", "Other Buddy");
        setAvailability(target, true);
        String original = idOf(createDirected(elder, userId(target)).andExpect(status().isCreated()));
        decline(target, original);

        String copy = idOf(openToAll(elder, original)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("REQUESTED"))
                .andExpect(jsonPath("$.requestedBuddyId").doesNotExist())
                .andExpect(jsonPath("$.reopenedFromId").value(original))
                .andExpect(jsonPath("$.serviceNotes").value("Pick up my medicines"))
                .andExpect(jsonPath("$.addressLine").value("1 Main St"))
                .andExpect(jsonPath("$.city").value("Pune")));

        // Everyone nearby can now see it, and the declined original stays declined.
        openList(other).andExpect(jsonPath("$.content[*].id", org.hamcrest.Matchers.hasItem(copy)));
        mockMvc.perform(get("/api/v1/bookings/" + original).header("Authorization", "Bearer " + elder))
                .andExpect(jsonPath("$.status").value("REJECTED"));
    }

    @Test
    void openToAllWhileWaitingCancelsTheOriginal() throws Exception {
        String elder = register(uniqueEmail("elder"), "ELDER", "Asha Elder");
        String target = register(uniqueEmail("buddy"), "BUDDY", "Target Buddy");
        setAvailability(target, true);
        String original = idOf(createDirected(elder, userId(target)).andExpect(status().isCreated()));

        openToAll(elder, original).andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/bookings/" + original).header("Authorization", "Bearer " + elder))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("Opened to all buddies"));
        // The original buddy can no longer act on it.
        mockMvc.perform(post("/api/v1/bookings/" + original + "/accept").header("Authorization", "Bearer " + target))
                .andExpect(status().isConflict());
    }

    @Test
    void openToAllTwiceIsRejected() throws Exception {
        String elder = register(uniqueEmail("elder"), "ELDER", "Asha Elder");
        String target = register(uniqueEmail("buddy"), "BUDDY", "Target Buddy");
        setAvailability(target, true);
        String original = idOf(createDirected(elder, userId(target)).andExpect(status().isCreated()));
        decline(target, original);

        openToAll(elder, original).andExpect(status().isCreated());
        openToAll(elder, original).andExpect(status().isConflict());

        mockMvc.perform(get("/api/v1/bookings/mine/elder").param("size", "50").header("Authorization", "Bearer " + elder))
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void openToAllBelongsToTheOwnerOnly() throws Exception {
        String elder = register(uniqueEmail("elder"), "ELDER", "Asha Elder");
        String stranger = register(uniqueEmail("elder"), "ELDER", "Other Elder");
        String target = register(uniqueEmail("buddy"), "BUDDY", "Target Buddy");
        setAvailability(target, true);
        String original = idOf(createDirected(elder, userId(target)).andExpect(status().isCreated()));

        openToAll(stranger, original).andExpect(status().isNotFound());
        openToAll(target, original).andExpect(status().isForbidden());
    }

    @Test
    void openToAllNeedsADirectedRequestThatHasNotBeenAccepted() throws Exception {
        String elder = register(uniqueEmail("elder"), "ELDER", "Asha Elder");
        String target = register(uniqueEmail("buddy"), "BUDDY", "Target Buddy");
        setAvailability(target, true);

        // Not directed.
        openToAll(elder, createUndirected(elder)).andExpect(status().isConflict());

        // Already accepted.
        String accepted = idOf(createDirected(elder, userId(target)).andExpect(status().isCreated()));
        mockMvc.perform(post("/api/v1/bookings/" + accepted + "/accept").header("Authorization", "Bearer " + target))
                .andExpect(status().isOk());
        openToAll(elder, accepted).andExpect(status().isConflict());
    }
}

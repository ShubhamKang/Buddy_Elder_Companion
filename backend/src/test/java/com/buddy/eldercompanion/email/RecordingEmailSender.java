package com.buddy.eldercompanion.email;

import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** Test-only sender: records what would have been sent and can be told to fail for an address. */
@Component
@Primary
@Profile("test")
public class RecordingEmailSender implements EmailSender {

    private final List<OutgoingEmail> sent = new CopyOnWriteArrayList<>();
    private final Map<String, Boolean> failures = new ConcurrentHashMap<>();

    @Override
    public void send(OutgoingEmail email) {
        Boolean permanent = failures.get(email.to());
        if (permanent != null) {
            throw new EmailDeliveryException("Simulated failure for test", permanent);
        }
        sent.add(email);
    }

    /** Every future send to {@code address} fails; {@code permanent} says whether to give up at once. */
    public void failFor(String address, boolean permanent) {
        failures.put(address, permanent);
    }

    public void recover(String address) {
        failures.remove(address);
    }

    public List<OutgoingEmail> sentTo(String address) {
        return sent.stream().filter(e -> e.to().equals(address)).toList();
    }
}

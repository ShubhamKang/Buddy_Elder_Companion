package com.buddy.eldercompanion.email;

/** The only kinds of event that send email. Booking events stay in-app. */
public enum EmailCategory {
    VERIFICATION,
    CARE_REMINDER,
    SOS
}

package com.buddy.eldercompanion.email;

/** Someone to email who may not have an account, such as an emergency contact. */
public record EmailRecipient(String email, String name) {
}

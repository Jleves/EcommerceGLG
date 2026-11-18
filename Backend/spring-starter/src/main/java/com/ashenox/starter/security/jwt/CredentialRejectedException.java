package com.ashenox.starter.security.jwt;

/** A known invalid identity or session, never an infrastructure failure. */
public class CredentialRejectedException extends IllegalArgumentException {
    public CredentialRejectedException(String message) { super(message); }
}

package wlv.ac.uk.inknote.linkedin;

/** Token is opaque and deliberately has no toString implementation. */
public final class LinkedInSession {
    public final String token, version, sub, name;
    public final Long expiresAt;
    public final boolean verified;
    public LinkedInSession(String token, Long expiresAt, String version, String sub, String name, boolean verified) {
        this.token = token; this.expiresAt = expiresAt; this.version = version;
        this.sub = sub; this.name = name; this.verified = verified;
    }
    public boolean expired(long now) { return expiresAt != null && expiresAt <= now; }
    public LinkedInSession invalidated() { return new LinkedInSession(token, expiresAt, version, sub, name, false); }
}

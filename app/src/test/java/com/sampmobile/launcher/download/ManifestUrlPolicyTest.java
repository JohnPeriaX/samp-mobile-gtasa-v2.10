package com.sampmobile.launcher.download;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

public final class ManifestUrlPolicyTest {
    private static final String APPROVED = "https://cdn.example.test,https://assets.example.test:8443";

    @Test
    public void acceptsOnlyExactApprovedHttpsOrigins() throws Exception {
        assertEquals("https://CDN.example.test/manifests/manifest.json",
                ManifestUrlPolicy.requireAllowedManifestUrl(
                        "https://CDN.example.test/manifests/manifest.json", APPROVED));
        assertEquals("https://assets.example.test:8443/manifest.json",
                ManifestUrlPolicy.requireAllowedManifestUrl(
                        "https://assets.example.test:8443/manifest.json", APPROVED));
    }

    @Test
    public void rejectsMissingAllowlistAndUnapprovedOrigins() throws Exception {
        expectRejected(() -> ManifestUrlPolicy.requireAllowedManifestUrl(
                "https://cdn.example.test/manifest.json", ""));
        expectRejected(() -> ManifestUrlPolicy.requireAllowedManifestUrl(
                "https://evil.example.test/manifest.json", APPROVED));
        expectRejected(() -> ManifestUrlPolicy.requireAllowedManifestUrl(
                "https://cdn.example.test:444/manifest.json", APPROVED));
    }

    @Test
    public void rejectsHttpCredentialsFragmentsAndDirectoryUrls() throws Exception {
        expectRejected(() -> ManifestUrlPolicy.requireAllowedManifestUrl(
                "http://cdn.example.test/manifest.json", APPROVED));
        expectRejected(() -> ManifestUrlPolicy.requireAllowedManifestUrl(
                "https://user:pass@cdn.example.test/manifest.json", APPROVED));
        expectRejected(() -> ManifestUrlPolicy.requireAllowedManifestUrl(
                "https://cdn.example.test/manifest.json#fragment", APPROVED));
        expectRejected(() -> ManifestUrlPolicy.requireAllowedManifestUrl(
                "https://cdn.example.test/manifests/", APPROVED));
    }

    @Test
    public void resolvesRelativeChunksOnTheApprovedManifestOrigin() throws Exception {
        assertEquals("https://cdn.example.test/manifests/game/chunk-001.bin",
                ManifestUrlPolicy.requireAllowedChunkUrl(
                        "https://cdn.example.test/manifests/", "game/chunk-001.bin", APPROVED));
        assertEquals("https://cdn.example.test/shared/chunk.bin",
                ManifestUrlPolicy.requireAllowedChunkUrl(
                        "https://cdn.example.test/manifests/", "../shared/chunk.bin", APPROVED));
    }

    @Test
    public void rejectsCrossOriginAndInsecureChunkUrls() throws Exception {
        expectRejected(() -> ManifestUrlPolicy.requireAllowedChunkUrl(
                "https://cdn.example.test/manifests/", "https://evil.example.test/chunk.bin", APPROVED));
        expectRejected(() -> ManifestUrlPolicy.requireAllowedChunkUrl(
                "https://cdn.example.test/manifests/", "//evil.example.test/chunk.bin", APPROVED));
        expectRejected(() -> ManifestUrlPolicy.requireAllowedChunkUrl(
                "https://cdn.example.test/manifests/", "http://cdn.example.test/chunk.bin", APPROVED));
        expectRejected(() -> ManifestUrlPolicy.requireAllowedChunkUrl(
                "https://cdn.example.test/manifests/", "https://assets.example.test:8443/chunk.bin", APPROVED));
    }

    @Test
    public void rejectsBroadOrMalformedAllowlistEntries() throws Exception {
        expectRejected(() -> ManifestUrlPolicy.requireAllowedManifestUrl(
                "https://cdn.example.test/manifest.json", "*.example.test"));
        expectRejected(() -> ManifestUrlPolicy.requireAllowedManifestUrl(
                "https://cdn.example.test/manifest.json", "https://cdn.example.test/path"));
    }

    private static void expectRejected(ThrowingCall call) throws Exception {
        try {
            call.run();
            fail("Expected URL policy rejection");
        } catch (java.io.IOException expected) {
            // Expected fail-closed behavior.
        }
    }

    private interface ThrowingCall {
        void run() throws Exception;
    }
}

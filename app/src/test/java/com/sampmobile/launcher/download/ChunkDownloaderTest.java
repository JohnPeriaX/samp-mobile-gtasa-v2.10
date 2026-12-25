package com.sampmobile.launcher.download;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public final class ChunkDownloaderTest {
    private static final String BASE_URL = "https://cdn.example.test/manifests/";
    private static final String ALLOWED_ORIGINS = "https://cdn.example.test";

    @Rule
    public final TemporaryFolder temporaryFolder = new TemporaryFolder();

    private static final ChunkDownloader.Listener NO_OP_LISTENER = new ChunkDownloader.Listener() {
        @Override
        public void onProgress(long bytesDone, long bytesTotal) {}

        @Override
        public void onChunkDone(int chunkIndex, int chunkCount) {}

        @Override
        public void onStatus(String message) {}
    };

    @Test
    public void resumesPartialChunkWithRangeAndVerifiesFinalBytes() throws Exception {
        byte[] expected = bytes("abcdef");
        byte[] prefix = bytes("abc");
        byte[] suffix = bytes("def");
        DataManifest.Package pkg = packageWithChunk("resume", "chunk.bin", expected);

        File packageDir = packageDir(pkg);
        File part = new File(packageDir, "0000.part");
        Files.write(part.toPath(), prefix);

        ScriptedFactory factory = new ScriptedFactory(
                new Response(HttpURLConnection.HTTP_PARTIAL, suffix));
        ChunkDownloader downloader = downloader(factory);

        assertTrue(downloader.downloadPackage(BASE_URL, pkg, NO_OP_LISTENER));
        assertEquals(1, factory.connections.size());
        assertEquals("bytes=3-", factory.connections.get(0).getRequestProperty("Range"));
        assertFalse(factory.connections.get(0).getInstanceFollowRedirects());
        assertArrayEquals(expected, Files.readAllBytes(new File(packageDir, "0000.chunk").toPath()));
        assertFalse(part.exists());
    }

    @Test
    public void restartsFromZeroWhenServerIgnoresRange() throws Exception {
        byte[] expected = bytes("abcdef");
        DataManifest.Package pkg = packageWithChunk("range-fallback", "chunk.bin", expected);

        File packageDir = packageDir(pkg);
        Files.write(new File(packageDir, "0000.part").toPath(), bytes("abc"));

        ScriptedFactory factory = new ScriptedFactory(
                new Response(HttpURLConnection.HTTP_OK, expected));
        ChunkDownloader downloader = downloader(factory);

        assertTrue(downloader.downloadPackage(BASE_URL, pkg, NO_OP_LISTENER));
        assertEquals("bytes=3-", factory.connections.get(0).getRequestProperty("Range"));
        assertArrayEquals(expected, Files.readAllBytes(new File(packageDir, "0000.chunk").toPath()));
    }

    @Test
    public void rejectsRedirectResponsesWithoutFollowingLocation() throws Exception {
        byte[] expected = bytes("abcdef");
        DataManifest.Package pkg = packageWithChunk("redirect", "chunk.bin", expected);
        Response redirect = new Response(HttpURLConnection.HTTP_MOVED_TEMP, new byte[0]);
        redirect.headers.put("Location", "https://evil.example.test/redirected.bin");
        ScriptedFactory factory = new ScriptedFactory(redirect);
        ChunkDownloader downloader = downloader(factory);

        expectDownloadFailure(downloader, pkg);

        assertEquals(3, factory.connections.size());
        for (FakeConnection connection : factory.connections) {
            assertFalse(connection.getInstanceFollowRedirects());
            assertEquals("cdn.example.test", connection.getURL().getHost());
        }
        assertFalse(new File(packageDir(pkg), "0000.chunk").exists());
    }

    @Test
    public void rejectsCrossOriginChunkBeforeOpeningAConnection() throws Exception {
        byte[] expected = bytes("abcdef");
        DataManifest.Chunk chunk = new DataManifest.Chunk(
                0, "https://evil.example.test/chunk.bin", expected.length, sha256(expected));
        DataManifest.Package pkg = new DataManifest.Package(
                "cross-origin", "Cross-origin fixture", expected.length, sha256(expected),
                Collections.singletonList(chunk));
        ScriptedFactory factory = new ScriptedFactory(new Response(
                HttpURLConnection.HTTP_OK, expected));

        try {
            downloader(factory).downloadPackage(BASE_URL, pkg, NO_OP_LISTENER);
            fail("Expected cross-origin URL rejection");
        } catch (IOException expectedFailure) {
            assertTrue(expectedFailure.getMessage().contains("approved manifest origin"));
        }
        assertTrue(factory.connections.isEmpty());
    }

    @Test
    public void rejectsSha256MismatchAndNeverPromotesCorruptChunk() throws Exception {
        byte[] expected = bytes("abcdef");
        byte[] corrupt = bytes("abcdeg");
        DataManifest.Package pkg = packageWithChunk("bad-hash", "chunk.bin", expected);
        ScriptedFactory factory = new ScriptedFactory(
                new Response(HttpURLConnection.HTTP_OK, corrupt));
        File packageDir = packageDir(pkg);

        expectDownloadFailure(downloader(factory), pkg);

        assertEquals(3, factory.connections.size());
        assertFalse(new File(packageDir, "0000.chunk").exists());
        File part = new File(packageDir, "0000.part");
        assertTrue(part.isFile());
        assertArrayEquals(corrupt, Files.readAllBytes(part.toPath()));
    }

    private ChunkDownloader downloader(ScriptedFactory factory) {
        return new ChunkDownloader(temporaryFolder.getRoot(), ALLOWED_ORIGINS,
                factory, millis -> {}, (tag, message) -> {});
    }

    private File packageDir(DataManifest.Package pkg) throws IOException {
        File dir = new File(temporaryFolder.getRoot(), pkg.id);
        assertTrue("Could not create package fixture directory", dir.mkdirs() || dir.isDirectory());
        return dir;
    }

    private static DataManifest.Package packageWithChunk(String id, String url, byte[] contents)
            throws Exception {
        String hash = sha256(contents);
        DataManifest.Chunk chunk = new DataManifest.Chunk(0, url, contents.length, hash);
        return new DataManifest.Package(id, id, contents.length, hash,
                Collections.singletonList(chunk));
    }

    private static void expectDownloadFailure(ChunkDownloader downloader, DataManifest.Package pkg)
            throws Exception {
        try {
            downloader.downloadPackage(BASE_URL, pkg, NO_OP_LISTENER);
            fail("Expected download failure");
        } catch (IOException expected) {
            // Expected: redirects and integrity failures are not accepted as completed chunks.
            assertNotNull(expected.getMessage());
        }
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static String sha256(byte[] bytes) throws Exception {
        return ChunkDownloader.toHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static final class ScriptedFactory implements ChunkDownloader.ConnectionFactory {
        private final Response response;
        private final List<FakeConnection> connections = new ArrayList<>();

        private ScriptedFactory(Response response) {
            this.response = response;
        }

        @Override
        public HttpURLConnection open(URL url) {
            FakeConnection connection = new FakeConnection(url, response);
            connections.add(connection);
            return connection;
        }
    }

    private static final class Response {
        private final int statusCode;
        private final byte[] body;
        private final Map<String, String> headers = new HashMap<>();

        private Response(int statusCode, byte[] body) {
            this.statusCode = statusCode;
            this.body = body.clone();
        }
    }

    private static final class FakeConnection extends HttpURLConnection {
        private final Response response;

        private FakeConnection(URL url, Response response) {
            super(url);
            this.response = response;
        }

        @Override
        public int getResponseCode() {
            return response.statusCode;
        }

        @Override
        public InputStream getInputStream() throws IOException {
            if (response.statusCode != HTTP_OK && response.statusCode != HTTP_PARTIAL) {
                throw new IOException("Unexpected response body read for HTTP " + response.statusCode);
            }
            return new ByteArrayInputStream(response.body);
        }

        @Override
        public String getHeaderField(String name) {
            return response.headers.get(name);
        }

        @Override
        public void disconnect() {}

        @Override
        public boolean usingProxy() {
            return false;
        }

        @Override
        public void connect() {}
    }
}

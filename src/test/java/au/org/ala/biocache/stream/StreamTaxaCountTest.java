package au.org.ala.biocache.stream;

import au.org.ala.biocache.dto.SpatialSearchRequestDTO;
import org.apache.solr.client.solrj.io.Tuple;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import static au.org.ala.biocache.dto.OccurrenceIndex.NAMES_AND_LSID;
import static org.junit.jupiter.api.Assertions.*;

class StreamTaxaCountTest {

    /** Simulates a client that went away: every write fails with "Broken pipe". */
    static class BrokenPipeOutputStream extends OutputStream {
        int writeAttempts = 0;

        @Override
        public void write(int b) throws IOException {
            writeAttempts++;
            throw new IOException("Broken pipe");
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            writeAttempts++;
            throw new IOException("Broken pipe");
        }
    }

    private static SpatialSearchRequestDTO request() {
        SpatialSearchRequestDTO request = new SpatialSearchRequestDTO();
        request.setFacets(new String[]{NAMES_AND_LSID});
        return request;
    }

    private static Tuple tuple(int i) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put(NAMES_AND_LSID, "Species name number " + i + "|https://id.example/" + i + "|Common name " + i + "|Animalia|Family" + i);
        map.put("count(*)", 10L + i);
        return new Tuple(map);
    }

    @Test
    void stopsWritingAfterClientAbort() {
        BrokenPipeOutputStream out = new BrokenPipeOutputStream();
        StreamTaxaCount stream = new StreamTaxaCount(null, null, request(), false, out);

        // Jackson buffers output, so the first failing write happens after a few KB of data
        int i = 0;
        while (stream.process(tuple(i))) {
            i++;
            assertTrue(i < 10_000, "stream never noticed the client abort");
        }
        int attemptsAtAbort = out.writeAttempts;
        assertTrue(stream.clientAborted);

        // remaining tuples and the final flush must not touch the output anymore
        for (int j = 0; j < 1000; j++) {
            assertFalse(stream.process(tuple(i + j)));
        }
        stream.flush();
        assertEquals(attemptsAtAbort, out.writeAttempts);
    }

    @Test
    void writesAllTaxaForConnectedClient() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        StreamTaxaCount stream = new StreamTaxaCount(null, null, request(), false, out);

        for (int i = 0; i < 3; i++) {
            assertTrue(stream.process(tuple(i)));
        }
        stream.flush();

        String json = out.toString(StandardCharsets.UTF_8);
        assertFalse(stream.clientAborted);
        assertTrue(json.startsWith("["));
        assertTrue(json.endsWith("]"));
        assertTrue(json.contains("Species name number 2"));
    }
}

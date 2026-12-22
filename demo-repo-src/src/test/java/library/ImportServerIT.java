package library;

import java.net.ServerSocket;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Slow test: waits for the legacy import service to connect. Run with -Pintegration. */
@Tag("integration")
class ImportServerIT {
    @Test
    void receivesMembersFromLegacyService() throws Exception {
        try (ServerSocket server = new ServerSocket(18080)) {
            System.out.println("waiting for the legacy import service on port 18080...");
            server.accept().close();
        }
    }
}

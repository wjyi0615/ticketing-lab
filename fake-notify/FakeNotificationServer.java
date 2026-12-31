import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Executors;

/**
 * 가짜 알림 서버. 실제로 이용자에게 보내지는 않는다. 실행: java FakeNotificationServer.java
 *
 * POST   /notifications   알림 요청. Idempotency-Key 헤더가 같으면 이용자에게는 한 번만 보낸 것으로 본다
 * GET    /notifications   멱등키(주문 번호)별 요청 횟수 (실험 확인용)
 * DELETE /notifications   모두 지우기 (실험 준비용)
 */
public class FakeNotificationServer {

    private static final Map<String, Integer> requests = new TreeMap<>();

    public static void main(String[] args) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(9091), 1024);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/notifications", FakeNotificationServer::notifications);
        server.start();
        System.out.println("fake-notify: http://localhost:9091");
    }

    private static void notifications(HttpExchange exchange) throws IOException {
        StringBuilder body = new StringBuilder();
        synchronized (requests) {
            switch (exchange.getRequestMethod()) {
                case "POST" -> requests.merge(exchange.getRequestHeaders().getFirst("Idempotency-Key"), 1, Integer::sum);
                case "DELETE" -> requests.clear();
                default -> requests.forEach((orderId, count) -> body.append(orderId).append(' ').append(count).append('\n'));
            }
        }
        byte[] bytes = body.toString().getBytes();
        exchange.sendResponseHeaders(200, bytes.length == 0 ? -1 : bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}

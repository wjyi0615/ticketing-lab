import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Executors;

/**
 * 가짜 결제 서버. 실제 돈은 오가지 않는다. 실행: java FakePaymentServer.java
 * 결제를 먼저 기록하고 0.5초 뒤에 응답해서, 응답을 받기 전에 앱이 죽는 상황을 만들기 쉽게 한다.
 *
 * POST   /payments?orderId=..&amount=..   결제. Idempotency-Key 헤더가 전에 본 값이면 다시 결제하지 않는다
 * GET    /payments/{orderId}              결제 여부
 * DELETE /payments/{orderId}              결제 취소
 * GET    /charges                         주문별 결제 횟수 (실험 확인용)
 * DELETE /charges                         모두 지우기 (실험 준비용)
 */
public class FakePaymentServer {

    private static final long DELAY_MILLIS = 500;

    private static final Map<String, Integer> charges = new TreeMap<>();
    private static final Set<String> usedKeys = new HashSet<>();

    public static void main(String[] args) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(9090), 1024);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/payments", FakePaymentServer::payments);
        server.createContext("/charges", FakePaymentServer::charges);
        server.start();
        System.out.println("fake-pg: http://localhost:9090");
    }

    private static void payments(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod();
        if (method.equals("POST")) {
            String orderId = exchange.getRequestURI().getQuery().replaceFirst("^orderId=([^&]+).*", "$1");
            charge(orderId, exchange.getRequestHeaders().getFirst("Idempotency-Key"));
            sleep();
            respond(exchange, 200, "{\"paid\":true}");
        } else if (method.equals("DELETE")) {
            synchronized (charges) {
                charges.remove(path.substring("/payments/".length()));
            }
            respond(exchange, 200, "{\"paid\":false}");
        } else {
            boolean paid;
            synchronized (charges) {
                paid = charges.containsKey(path.substring("/payments/".length()));
            }
            respond(exchange, 200, "{\"paid\":" + paid + "}");
        }
    }

    private static void charge(String orderId, String key) {
        synchronized (charges) {
            if (key == null || usedKeys.add(key)) {
                charges.merge(orderId, 1, Integer::sum);
            }
        }
    }

    private static void charges(HttpExchange exchange) throws IOException {
        StringBuilder body = new StringBuilder();
        synchronized (charges) {
            if (exchange.getRequestMethod().equals("DELETE")) {
                charges.clear();
                usedKeys.clear();
            }
            charges.forEach((orderId, count) -> body.append(orderId).append(' ').append(count).append('\n'));
        }
        respond(exchange, 200, body.toString());
    }

    private static void sleep() {
        try {
            Thread.sleep(DELAY_MILLIS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes();
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import entities.Book;
import entities.Borrow;
import entities.Card;
import queries.ApiResult;
import queries.BookQueryConditions;
import queries.BookQueryResults;
import queries.BorrowHistories;
import queries.CardList;
import queries.SortOrder;
import utils.ConnectConfig;
import utils.DatabaseConnector;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.Executors;

public class ApiServer {

    private static final Gson GSON = new Gson();
    private static final SimpleDateFormat DATE_FORMAT = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

    public static void main(String[] args) {
        try {
            DATE_FORMAT.setTimeZone(TimeZone.getDefault());
            ConnectConfig conf = new ConnectConfig();

            HttpServer server = HttpServer.create(new InetSocketAddress(8000), 0);
            server.createContext("/", exchange -> handleRoot(exchange));
            server.createContext("/health", exchange -> handleHealth(exchange));
            server.createContext("/book", exchange -> dispatch(conf, exchange, ApiServer::handleBook));
            server.createContext("/book/stock", exchange -> dispatch(conf, exchange, ApiServer::handleBookStock));
            server.createContext("/book/import", exchange -> dispatch(conf, exchange, ApiServer::handleBookImport));
            server.createContext("/card", exchange -> dispatch(conf, exchange, ApiServer::handleCard));
            server.createContext("/borrow", exchange -> dispatch(conf, exchange, ApiServer::handleBorrow));
            server.createContext("/borrow/return", exchange -> dispatch(conf, exchange, ApiServer::handleBorrowReturn));
            server.createContext("/reset", exchange -> dispatch(conf, exchange, ApiServer::handleReset));

            server.setExecutor(Executors.newCachedThreadPool());
            server.start();
            System.out.println("API server started at http://localhost:8000");
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @FunctionalInterface
    private interface DbHandler {
        void handle(RequestContext ctx, HttpExchange exchange) throws Exception;
    }

    private static class RequestContext {
        private final DatabaseConnector connector;
        private final LibraryManagementSystem library;

        private RequestContext(ConnectConfig conf) throws Exception {
            this.connector = new DatabaseConnector(conf);
            if (!this.connector.connect()) {
                throw new SQLException("Failed to connect to database");
            }
            this.library = new LibraryManagementSystemImpl(this.connector);
        }

        private void close() {
            this.connector.release();
        }
    }

    private static void dispatch(ConnectConfig conf, HttpExchange exchange, DbHandler handler) throws IOException {
        if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendNoContent(exchange);
            return;
        }

        RequestContext ctx = null;
        try {
            ctx = new RequestContext(conf);
            handler.handle(ctx, exchange);
        } catch (IllegalArgumentException e) {
            sendError(exchange, 400, e.getMessage());
        } catch (Exception e) {
            e.printStackTrace();
            sendError(exchange, 500, e.getMessage());
        } finally {
            if (ctx != null) {
                ctx.close();
            }
        }
    }

    private static void handleRoot(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendMethodNotAllowed(exchange);
            return;
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("service", "library-management-api");
        data.put("status", "ok");
        data.put("endpoints", new String[]{
                "GET /health",
                "GET/POST/PUT/DELETE /book",
                "POST /book/stock",
                "POST /book/import",
                "GET/POST/PUT/DELETE /card",
                "GET /borrow (cardID optional), POST /borrow",
                "PUT/POST /borrow/return",
                "POST /reset"
        });
        sendJson(exchange, 200, data);
    }

    private static void handleHealth(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendMethodNotAllowed(exchange);
            return;
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("ok", true);
        data.put("time", System.currentTimeMillis());
        sendJson(exchange, 200, data);
    }

    private static void handleBook(RequestContext ctx, HttpExchange exchange) throws Exception {
        String method = exchange.getRequestMethod();
        if ("GET".equalsIgnoreCase(method)) {
            handleGetBooks(ctx, exchange);
            return;
        }
        if ("POST".equalsIgnoreCase(method)) {
            handleCreateBook(ctx, exchange);
            return;
        }
        if ("PUT".equalsIgnoreCase(method)) {
            handleUpdateBook(ctx, exchange);
            return;
        }
        if ("DELETE".equalsIgnoreCase(method)) {
            handleDeleteBook(ctx, exchange);
            return;
        }
        sendMethodNotAllowed(exchange);
    }

    private static void handleGetBooks(RequestContext ctx, HttpExchange exchange) throws IOException {
        Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
        BookQueryConditions conditions = new BookQueryConditions();

        setIfPresent(query.get("category"), conditions::setCategory);
        setIfPresent(query.get("title"), conditions::setTitle);
        setIfPresent(query.get("press"), conditions::setPress);
        setIfPresent(query.get("author"), conditions::setAuthor);
        setIfPresent(query.get("keyword"), conditions::setTitle);

        Integer minPublishYear = parseOptionalInt(query.get("minPublishYear"));
        Integer maxPublishYear = parseOptionalInt(query.get("maxPublishYear"));
        Double minPrice = parseOptionalDouble(query.get("minPrice"));
        Double maxPrice = parseOptionalDouble(query.get("maxPrice"));
        if (minPublishYear != null) {
            conditions.setMinPublishYear(minPublishYear);
        }
        if (maxPublishYear != null) {
            conditions.setMaxPublishYear(maxPublishYear);
        }
        if (minPrice != null) {
            conditions.setMinPrice(minPrice);
        }
        if (maxPrice != null) {
            conditions.setMaxPrice(maxPrice);
        }

        Book.SortColumn sortBy = parseSortColumn(query.get("sortBy"));
        SortOrder sortOrder = parseSortOrder(query.get("sortOrder"));
        if (sortBy != null) {
            conditions.setSortBy(sortBy);
        }
        if (sortOrder != null) {
            conditions.setSortOrder(sortOrder);
        }

        ApiResult result = ctx.library.queryBook(conditions);
        if (!result.ok) {
            sendError(exchange, 400, result.message);
            return;
        }

        BookQueryResults payload = (BookQueryResults) result.payload;
        List<Map<String, Object>> response = new ArrayList<>();
        for (Book book : payload.getResults()) {
            response.add(toBookMap(book));
        }
        sendJson(exchange, 200, response);
    }

    private static void handleCreateBook(RequestContext ctx, HttpExchange exchange) throws IOException {
        JsonObject body = parseBody(exchange);

        // Compatibility fallback: if client accidentally posts import payload to /book,
        // still treat it as file-path batch import instead of returning "category is required".
        String importPath = firstPresentString(body, "path", "filePath", "u", "U");
        if (importPath != null && !importPath.trim().isEmpty()) {
            try {
                List<Book> books = parseBooksFromFile(importPath.trim());
                if (books.isEmpty()) {
                    throw new IllegalArgumentException("No valid book records found in file");
                }

                ApiResult importResult = ctx.library.storeBook(books);
                if (!importResult.ok) {
                    sendError(exchange, 400, importResult.message);
                    return;
                }

                Map<String, Object> response = new LinkedHashMap<>();
                response.put("ok", true);
                response.put("imported", books.size());
                sendJson(exchange, 200, response);
                return;
            } catch (Exception e) {
                if (e instanceof IllegalArgumentException) {
                    throw (IllegalArgumentException) e;
                }
                throw new IOException(e);
            }
        }

        String category = requiredString(body, "category");
        String title = requiredString(body, "title");
        String press = requiredString(body, "press");
        Integer publishYear = requiredInt(body, "publishYear");
        String author = requiredString(body, "author");
        Double price = requiredDouble(body, "price");
        Integer stock = requiredInt(body, "stock");

        Book book = new Book();
        book.setCategory(category);
        book.setTitle(title);
        book.setPress(press);
        book.setPublishYear(publishYear);
        book.setAuthor(author);
        book.setPrice(price);
        book.setStock(stock);

        ApiResult result = ctx.library.storeBook(book);
        if (!result.ok) {
            sendError(exchange, 400, result.message);
            return;
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("ok", true);
        response.put("data", toBookMap(book));
        sendJson(exchange, 200, response);
    }

    private static void handleUpdateBook(RequestContext ctx, HttpExchange exchange) throws IOException {
        JsonObject body = parseBody(exchange);
        Integer id = firstPresentInt(body, "id", "bookId");
        if (id == null) {
            throw new IllegalArgumentException("book id is required");
        }

        Book book = new Book();
        book.setBookId(id);
        book.setCategory(requiredString(body, "category"));
        book.setTitle(requiredString(body, "title"));
        book.setPress(requiredString(body, "press"));
        book.setPublishYear(requiredInt(body, "publishYear"));
        book.setAuthor(requiredString(body, "author"));
        book.setPrice(requiredDouble(body, "price"));
        book.setStock(optionalInt(body, "stock") == null ? 0 : optionalInt(body, "stock"));

        ApiResult result = ctx.library.modifyBookInfo(book);
        if (!result.ok) {
            sendError(exchange, 400, result.message);
            return;
        }

        sendJson(exchange, 200, successMessage("Book updated"));
    }

    private static void handleDeleteBook(RequestContext ctx, HttpExchange exchange) throws IOException {
        Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
        Integer id = firstPresentInt(query, "id", "bookId");
        if (id == null) {
            throw new IllegalArgumentException("book id is required");
        }

        ApiResult result = ctx.library.removeBook(id);
        if (!result.ok) {
            sendError(exchange, 400, result.message);
            return;
        }

        sendJson(exchange, 200, successMessage("Book removed"));
    }

    private static void handleBookStock(RequestContext ctx, HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        if (!("POST".equalsIgnoreCase(method) || "PATCH".equalsIgnoreCase(method))) {
            sendMethodNotAllowed(exchange);
            return;
        }

        JsonObject body = parseBody(exchange);
        Integer bookId = firstPresentInt(body, "bookId", "id");
        Integer deltaStock = firstPresentInt(body, "deltaStock", "delta");
        if (bookId == null || deltaStock == null) {
            throw new IllegalArgumentException("bookId and deltaStock are required");
        }

        ApiResult result = ctx.library.incBookStock(bookId, deltaStock);
        if (!result.ok) {
            sendError(exchange, 400, result.message);
            return;
        }

        sendJson(exchange, 200, successMessage("Stock updated"));
    }

    private static void handleBookImport(RequestContext ctx, HttpExchange exchange) throws Exception {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendMethodNotAllowed(exchange);
            return;
        }

        JsonObject body = parseBody(exchange);
        String pathText = firstPresentString(body, "path", "filePath", "u", "U");
        if (pathText == null || pathText.trim().isEmpty()) {
            throw new IllegalArgumentException("path is required");
        }

        List<Book> books = parseBooksFromFile(pathText.trim());
        if (books.isEmpty()) {
            throw new IllegalArgumentException("No valid book records found in file");
        }

        ApiResult result = ctx.library.storeBook(books);
        if (!result.ok) {
            sendError(exchange, 400, result.message);
            return;
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("ok", true);
        response.put("imported", books.size());
        sendJson(exchange, 200, response);
    }

    private static void handleCard(RequestContext ctx, HttpExchange exchange) throws Exception {
        String method = exchange.getRequestMethod();
        if ("GET".equalsIgnoreCase(method)) {
            handleGetCards(ctx, exchange);
            return;
        }
        if ("POST".equalsIgnoreCase(method)) {
            handleCreateCard(ctx, exchange);
            return;
        }
        if ("PUT".equalsIgnoreCase(method)) {
            handleUpdateCard(ctx, exchange);
            return;
        }
        if ("DELETE".equalsIgnoreCase(method)) {
            handleDeleteCard(ctx, exchange);
            return;
        }
        sendMethodNotAllowed(exchange);
    }

    private static void handleGetCards(RequestContext ctx, HttpExchange exchange) throws IOException {
        ApiResult result = ctx.library.showCards();
        if (!result.ok) {
            sendError(exchange, 400, result.message);
            return;
        }

        CardList payload = (CardList) result.payload;
        List<Map<String, Object>> response = new ArrayList<>();
        for (Card card : payload.getCards()) {
            response.add(toCardMap(card));
        }
        sendJson(exchange, 200, response);
    }

    private static void handleCreateCard(RequestContext ctx, HttpExchange exchange) throws IOException {
        JsonObject body = parseBody(exchange);
        String name = requiredString(body, "name");
        String department = requiredString(body, "department");
        String typeRaw = requiredString(body, "type");
        Card.CardType type = parseCardType(typeRaw);
        if (type == null) {
            throw new IllegalArgumentException("invalid card type");
        }

        Card card = new Card();
        card.setName(name);
        card.setDepartment(department);
        card.setType(type);

        ApiResult result = ctx.library.registerCard(card);
        if (!result.ok) {
            sendError(exchange, 400, result.message);
            return;
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("ok", true);
        response.put("data", toCardMap(card));
        sendJson(exchange, 200, response);
    }

    private static void handleUpdateCard(RequestContext ctx, HttpExchange exchange) throws Exception {
        JsonObject body = parseBody(exchange);
        Integer id = firstPresentInt(body, "id", "cardID", "cardId");
        if (id == null) {
            throw new IllegalArgumentException("card id is required");
        }

        String name = requiredString(body, "name");
        String department = requiredString(body, "department");
        Card.CardType type = parseCardType(requiredString(body, "type"));
        if (type == null) {
            throw new IllegalArgumentException("invalid card type");
        }

        Connection conn = ctx.connector.getConn();
        String sql = "update `card` set `name` = ?, `department` = ?, `type` = ? where `card_id` = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, name);
            stmt.setString(2, department);
            stmt.setString(3, type.getStr());
            stmt.setInt(4, id);

            int affected = stmt.executeUpdate();
            if (affected != 1) {
                rollback(conn);
                sendError(exchange, 400, "Card not found or no change applied");
                return;
            }
            commit(conn);
            sendJson(exchange, 200, successMessage("Card updated"));
        } catch (Exception e) {
            rollback(conn);
            throw e;
        }
    }

    private static void handleDeleteCard(RequestContext ctx, HttpExchange exchange) throws IOException {
        Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
        Integer id = firstPresentInt(query, "cardID", "cardId", "id");
        if (id == null) {
            throw new IllegalArgumentException("card id is required");
        }

        ApiResult result = ctx.library.removeCard(id);
        if (!result.ok) {
            sendError(exchange, 400, result.message);
            return;
        }

        sendJson(exchange, 200, successMessage("Card removed"));
    }

    private static void handleBorrow(RequestContext ctx, HttpExchange exchange) throws Exception {
        String method = exchange.getRequestMethod();
        if ("GET".equalsIgnoreCase(method)) {
            handleGetBorrowHistory(ctx, exchange);
            return;
        }
        if ("POST".equalsIgnoreCase(method)) {
            handleBorrowBook(ctx, exchange);
            return;
        }
        sendMethodNotAllowed(exchange);
    }

    private static void handleGetBorrowHistory(RequestContext ctx, HttpExchange exchange) throws Exception {
        Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
        Integer cardId = firstPresentInt(query, "cardID", "cardId", "id");

        if (cardId == null) {
            sendJson(exchange, 200, queryAllBorrowHistory(ctx.connector.getConn()));
            return;
        }

        ApiResult result = ctx.library.showBorrowHistory(cardId);
        if (!result.ok) {
            sendError(exchange, 400, result.message);
            return;
        }

        BorrowHistories payload = (BorrowHistories) result.payload;
        List<Map<String, Object>> response = new ArrayList<>();
        for (BorrowHistories.Item item : payload.getItems()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("cardID", item.getCardId());
            row.put("bookID", item.getBookId());
            row.put("category", item.getCategory());
            row.put("title", item.getTitle());
            row.put("author", item.getAuthor());
            row.put("borrowTimestamp", item.getBorrowTime());
            row.put("returnTimestamp", item.getReturnTime());
            row.put("borrowTime", formatTimestamp(item.getBorrowTime()));
            row.put("returnTime", formatTimestamp(item.getReturnTime()));
            row.put("returned", item.getReturnTime() > 0);
            response.add(row);
        }
        sendJson(exchange, 200, response);
    }

    private static List<Map<String, Object>> queryAllBorrowHistory(Connection conn) throws Exception {
        String sql = "select b.`card_id`, b.`book_id`, k.`category`, k.`title`, k.`author`, b.`borrow_time`, b.`return_time` " +
                "from `borrow` b left join `book` k on b.`book_id` = k.`book_id` " +
                "order by b.`borrow_time` desc, b.`book_id` asc";

        try (PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {
            List<Map<String, Object>> response = new ArrayList<>();
            while (rs.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                long borrowTimestamp = rs.getLong("borrow_time");
                long returnTimestamp = rs.getLong("return_time");
                row.put("cardID", rs.getInt("card_id"));
                row.put("bookID", rs.getInt("book_id"));
                row.put("category", rs.getString("category"));
                row.put("title", rs.getString("title"));
                row.put("author", rs.getString("author"));
                row.put("borrowTimestamp", borrowTimestamp);
                row.put("returnTimestamp", returnTimestamp);
                row.put("borrowTime", formatTimestamp(borrowTimestamp));
                row.put("returnTime", formatTimestamp(returnTimestamp));
                row.put("returned", returnTimestamp > 0);
                response.add(row);
            }
            commit(conn);
            return response;
        } catch (Exception e) {
            rollback(conn);
            throw e;
        }
    }

    private static void handleBorrowBook(RequestContext ctx, HttpExchange exchange) throws IOException {
        JsonObject body = parseBody(exchange);
        Integer cardId = firstPresentInt(body, "cardID", "cardId");
        Integer bookId = firstPresentInt(body, "bookID", "bookId");
        if (cardId == null || bookId == null) {
            throw new IllegalArgumentException("cardID and bookID are required");
        }

        Long borrowTime = firstPresentLong(body, "borrowTime");
        if (borrowTime == null || borrowTime <= 0) {
            borrowTime = System.currentTimeMillis();
        }

        Borrow borrow = new Borrow(bookId, cardId);
        borrow.setBorrowTime(borrowTime);

        ApiResult result = ctx.library.borrowBook(borrow);
        if (!result.ok) {
            sendError(exchange, 400, result.message);
            return;
        }

        sendJson(exchange, 200, successMessage("Book borrowed"));
    }

    private static void handleBorrowReturn(RequestContext ctx, HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        if (!("PUT".equalsIgnoreCase(method) || "POST".equalsIgnoreCase(method))) {
            sendMethodNotAllowed(exchange);
            return;
        }

        JsonObject body = parseBody(exchange);
        Integer cardId = firstPresentInt(body, "cardID", "cardId");
        Integer bookId = firstPresentInt(body, "bookID", "bookId");
        if (cardId == null || bookId == null) {
            throw new IllegalArgumentException("cardID and bookID are required");
        }

        Long returnTime = firstPresentLong(body, "returnTime");
        if (returnTime == null || returnTime <= 0) {
            returnTime = System.currentTimeMillis();
        }

        Borrow borrow = new Borrow(bookId, cardId);
        borrow.setReturnTime(returnTime);
        ApiResult result = ctx.library.returnBook(borrow);
        if (!result.ok) {
            sendError(exchange, 400, result.message);
            return;
        }

        sendJson(exchange, 200, successMessage("Book returned"));
    }

    private static void handleReset(RequestContext ctx, HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendMethodNotAllowed(exchange);
            return;
        }

        ApiResult result = ctx.library.resetDatabase();
        if (!result.ok) {
            sendError(exchange, 400, result.message);
            return;
        }
        sendJson(exchange, 200, successMessage("Database reset"));
    }

    private static void sendJson(HttpExchange exchange, int statusCode, Object data) throws IOException {
        byte[] payload = GSON.toJson(data).getBytes(StandardCharsets.UTF_8);
        Headers headers = exchange.getResponseHeaders();
        addCors(headers);
        headers.set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(statusCode, payload.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(payload);
        }
    }

    private static void sendError(HttpExchange exchange, int statusCode, String message) throws IOException {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("ok", false);
        response.put("message", message == null ? "Unknown error" : message);
        sendJson(exchange, statusCode, response);
    }

    private static void sendMethodNotAllowed(HttpExchange exchange) throws IOException {
        sendError(exchange, 405, "Method Not Allowed");
    }

    private static void sendNoContent(HttpExchange exchange) throws IOException {
        Headers headers = exchange.getResponseHeaders();
        addCors(headers);
        exchange.sendResponseHeaders(204, -1);
        exchange.close();
    }

    private static void addCors(Headers headers) {
        headers.set("Access-Control-Allow-Origin", "*");
        headers.set("Access-Control-Allow-Methods", "GET,POST,PUT,DELETE,PATCH,OPTIONS");
        headers.set("Access-Control-Allow-Headers", "Content-Type");
    }

    private static JsonObject parseBody(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        if (body == null || body.trim().isEmpty()) {
            return new JsonObject();
        }
        try {
            JsonObject obj = GSON.fromJson(body, JsonObject.class);
            if (obj == null) {
                return new JsonObject();
            }
            return obj;
        } catch (JsonSyntaxException e) {
            throw new IllegalArgumentException("Invalid JSON body");
        }
    }

    private static String readBody(HttpExchange exchange) throws IOException {
        InputStream input = exchange.getRequestBody();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[1024];
        int len;
        while ((len = input.read(buffer)) != -1) {
            output.write(buffer, 0, len);
        }
        return new String(output.toByteArray(), StandardCharsets.UTF_8);
    }

    private static Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> query = new HashMap<>();
        if (rawQuery == null || rawQuery.trim().isEmpty()) {
            return query;
        }
        String[] pairs = rawQuery.split("&");
        for (String pair : pairs) {
            if (pair == null || pair.isEmpty()) {
                continue;
            }
            int idx = pair.indexOf('=');
            if (idx < 0) {
                query.put(urlDecode(pair), "");
            } else {
                String key = urlDecode(pair.substring(0, idx));
                String value = urlDecode(pair.substring(idx + 1));
                query.put(key, value);
            }
        }
        return query;
    }

    private static String urlDecode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    private static String requiredString(JsonObject body, String key) {
        String value = optionalString(body, key);
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(key + " is required");
        }
        return value.trim();
    }

    private static Integer requiredInt(JsonObject body, String key) {
        Integer value = optionalInt(body, key);
        if (value == null) {
            throw new IllegalArgumentException(key + " is required");
        }
        return value;
    }

    private static Double requiredDouble(JsonObject body, String key) {
        Double value = optionalDouble(body, key);
        if (value == null) {
            throw new IllegalArgumentException(key + " is required");
        }
        return value;
    }

    private static String optionalString(JsonObject body, String key) {
        if (body.has(key) && !body.get(key).isJsonNull()) {
            return body.get(key).getAsString();
        }
        return null;
    }

    private static String firstPresentString(JsonObject body, String... keys) {
        for (String key : keys) {
            String value = optionalString(body, key);
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private static Integer optionalInt(JsonObject body, String key) {
        try {
            if (body.has(key) && !body.get(key).isJsonNull()) {
                return body.get(key).getAsInt();
            }
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid integer value for " + key);
        }
        return null;
    }

    private static Double optionalDouble(JsonObject body, String key) {
        try {
            if (body.has(key) && !body.get(key).isJsonNull()) {
                return body.get(key).getAsDouble();
            }
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid number value for " + key);
        }
        return null;
    }

    private static Long optionalLong(JsonObject body, String key) {
        try {
            if (body.has(key) && !body.get(key).isJsonNull()) {
                return body.get(key).getAsLong();
            }
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid long value for " + key);
        }
        return null;
    }

    private static Integer firstPresentInt(JsonObject body, String... keys) {
        for (String key : keys) {
            Integer value = optionalInt(body, key);
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private static Long firstPresentLong(JsonObject body, String... keys) {
        for (String key : keys) {
            Long value = optionalLong(body, key);
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private static Integer firstPresentInt(Map<String, String> query, String... keys) {
        for (String key : keys) {
            Integer value = parseOptionalInt(query.get(key));
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private static Integer parseOptionalInt(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid integer value: " + value);
        }
    }

    private static Double parseOptionalDouble(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        try {
            return Double.parseDouble(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid number value: " + value);
        }
    }

    private static void setIfPresent(String value, java.util.function.Consumer<String> setter) {
        if (value != null && !value.trim().isEmpty()) {
            setter.accept(value.trim());
        }
    }

    private static List<Book> parseBooksFromFile(String pathText) throws IOException {
        Path filePath = Paths.get(pathText);
        if (!Files.exists(filePath) || !Files.isRegularFile(filePath)) {
            throw new IllegalArgumentException("File does not exist: " + pathText);
        }

        List<String> lines = Files.readAllLines(filePath, StandardCharsets.UTF_8);
        List<Book> books = new ArrayList<>();
        int lineNo = 0;
        for (String rawLine : lines) {
            lineNo++;
            if (rawLine == null) {
                continue;
            }
            String line = rawLine.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }

            List<String> cols = splitBookLine(line);
            if (cols.size() == 8) {
                cols = cols.subList(1, 8);
            }

            if (cols.size() != 7) {
                if (lineNo == 1 && looksLikeHeader(cols)) {
                    continue;
                }
                throw new IllegalArgumentException("Invalid column count at line " + lineNo + ": expected 7 or 8");
            }

            if (lineNo == 1 && looksLikeHeader(cols)) {
                continue;
            }

            Book book = new Book();
            book.setCategory(cols.get(0).trim());
            book.setTitle(cols.get(1).trim());
            book.setPress(cols.get(2).trim());
            book.setPublishYear(parseIntStrict(cols.get(3), "publishYear", lineNo));
            book.setAuthor(cols.get(4).trim());
            book.setPrice(parseDoubleStrict(cols.get(5), "price", lineNo));
            book.setStock(parseIntStrict(cols.get(6), "stock", lineNo));
            books.add(book);
        }

        return books;
    }

    private static List<String> splitBookLine(String line) {
        char delimiter = ',';
        if (line.indexOf('\t') >= 0) {
            delimiter = '\t';
        } else if (line.indexOf('|') >= 0) {
            delimiter = '|';
        } else if (line.indexOf(';') >= 0) {
            delimiter = ';';
        }

        // Support plain whitespace-delimited files:
        // category title press publishYear author price stock
        if (delimiter == ',' && line.indexOf(',') < 0) {
            String[] parts = line.trim().split("\\s+");
            List<String> colsBySpace = new ArrayList<>();
            for (String p : parts) {
                if (p != null && !p.isEmpty()) {
                    colsBySpace.add(p.trim());
                }
            }
            if (colsBySpace.size() >= 7) {
                return colsBySpace;
            }
        }

        List<String> cols = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                inQuotes = !inQuotes;
                continue;
            }
            if (c == delimiter && !inQuotes) {
                cols.add(current.toString().trim());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        cols.add(current.toString().trim());
        return cols;
    }

    private static boolean looksLikeHeader(List<String> cols) {
        if (cols.isEmpty()) {
            return false;
        }
        String first = cols.get(0).trim().toLowerCase();
        return "category".equals(first) || "分类".equals(first) || "book_id".equals(first) || "id".equals(first);
    }

    private static int parseIntStrict(String value, String field, int lineNo) {
        try {
            return Integer.parseInt(value.trim());
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid " + field + " at line " + lineNo + ": " + value);
        }
    }

    private static double parseDoubleStrict(String value, String field, int lineNo) {
        try {
            return Double.parseDouble(value.trim());
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid " + field + " at line " + lineNo + ": " + value);
        }
    }

    private static Book.SortColumn parseSortColumn(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        String key = value.trim().toLowerCase();
        switch (key) {
            case "book_id":
            case "bookid":
            case "id":
                return Book.SortColumn.BOOK_ID;
            case "category":
                return Book.SortColumn.CATEGORY;
            case "title":
                return Book.SortColumn.TITLE;
            case "press":
                return Book.SortColumn.PRESS;
            case "publish_year":
            case "publishyear":
            case "year":
                return Book.SortColumn.PUBLISH_YEAR;
            case "author":
                return Book.SortColumn.AUTHOR;
            case "price":
                return Book.SortColumn.PRICE;
            case "stock":
                return Book.SortColumn.STOCK;
            default:
                throw new IllegalArgumentException("Invalid sortBy value: " + value);
        }
    }

    private static SortOrder parseSortOrder(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        String key = value.trim().toLowerCase();
        if ("asc".equals(key)) {
            return SortOrder.ASC;
        }
        if ("desc".equals(key)) {
            return SortOrder.DESC;
        }
        throw new IllegalArgumentException("Invalid sortOrder value: " + value);
    }

    private static Card.CardType parseCardType(String value) {
        if (value == null) {
            return null;
        }
        String key = value.trim().toLowerCase();
        if ("teacher".equals(key) || "t".equals(key) || "教师".equals(value.trim())) {
            return Card.CardType.Teacher;
        }
        if ("student".equals(key) || "s".equals(key) || "学生".equals(value.trim())) {
            return Card.CardType.Student;
        }
        return null;
    }

    private static String cardTypeText(Card.CardType type) {
        if (type == Card.CardType.Teacher) {
            return "教师";
        }
        return "学生";
    }

    private static Map<String, Object> toBookMap(Book book) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", book.getBookId());
        item.put("bookId", book.getBookId());
        item.put("category", book.getCategory());
        item.put("title", book.getTitle());
        item.put("press", book.getPress());
        item.put("publishYear", book.getPublishYear());
        item.put("author", book.getAuthor());
        item.put("price", book.getPrice());
        item.put("stock", book.getStock());
        return item;
    }

    private static Map<String, Object> toCardMap(Card card) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", card.getCardId());
        item.put("cardID", card.getCardId());
        item.put("name", card.getName());
        item.put("department", card.getDepartment());
        item.put("type", cardTypeText(card.getType()));
        return item;
    }

    private static String formatTimestamp(long ts) {
        if (ts <= 0) {
            return "--";
        }
        synchronized (DATE_FORMAT) {
            return DATE_FORMAT.format(new Date(ts));
        }
    }

    private static Map<String, Object> successMessage(String message) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("ok", true);
        response.put("message", message);
        return response;
    }

    private static void rollback(Connection conn) {
        try {
            conn.rollback();
        } catch (Exception ignore) {
        }
    }

    private static void commit(Connection conn) {
        try {
            conn.commit();
        } catch (Exception ignore) {
        }
    }
}

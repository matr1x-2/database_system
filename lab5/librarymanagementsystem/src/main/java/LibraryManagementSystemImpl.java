import entities.Book;
import entities.Borrow;
import entities.Card;
import queries.*;
import utils.DBInitializer;
import utils.DatabaseType;
import utils.DatabaseConnector;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class LibraryManagementSystemImpl implements LibraryManagementSystem {

    private final DatabaseConnector connector;

    public LibraryManagementSystemImpl(DatabaseConnector connector) {
        this.connector = connector;
    }

    @Override
    public ApiResult storeBook(Book book) {
        if (book == null) {
            return new ApiResult(false, "Book is null");
        }

        Connection conn = connector.getConn();
        boolean reuseDenseId = shouldReuseDenseId();
        String sql = reuseDenseId
                ? "insert into `book` (`book_id`, `category`, `title`, `press`, `publish_year`, `author`, `price`, `stock`) values (?, ?, ?, ?, ?, ?, ?, ?)"
                : "insert into `book` (`category`, `title`, `press`, `publish_year`, `author`, `price`, `stock`) values (?, ?, ?, ?, ?, ?, ?)";

        try (PreparedStatement stmt = reuseDenseId
                ? conn.prepareStatement(sql)
                : conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            int paramIndex = 1;
            int nextBookId = -1;
            if (reuseDenseId) {
                nextBookId = nextAvailableId(conn, "book", "book_id");
                stmt.setInt(paramIndex++, nextBookId);
            }

            stmt.setString(paramIndex++, book.getCategory());
            stmt.setString(paramIndex++, book.getTitle());
            stmt.setString(paramIndex++, book.getPress());
            stmt.setInt(paramIndex++, book.getPublishYear());
            stmt.setString(paramIndex++, book.getAuthor());
            stmt.setDouble(paramIndex++, book.getPrice());
            stmt.setInt(paramIndex, book.getStock());

            int affected = stmt.executeUpdate();
            if (affected != 1) {
                rollback(conn);
                return new ApiResult(false, "Failed to insert book");
            }

            if (reuseDenseId) {
                book.setBookId(nextBookId);
            } else {
                try (ResultSet rs = stmt.getGeneratedKeys()) {
                    if (rs.next()) {
                        book.setBookId(rs.getInt(1));
                    } else {
                        rollback(conn);
                        return new ApiResult(false, "Failed to fetch generated book id");
                    }
                }
            }

            commit(conn);
            return new ApiResult(true, null);
        } catch (Exception e) {
            rollback(conn);
            return new ApiResult(false, e.getMessage());
        }
    }

    @Override
    public ApiResult incBookStock(int bookId, int deltaStock) {
        Connection conn = connector.getConn();
        String sql = "update `book` set `stock` = `stock` + ? where `book_id` = ? and `stock` + ? >= 0";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, deltaStock);
            stmt.setInt(2, bookId);
            stmt.setInt(3, deltaStock);

            int affected = stmt.executeUpdate();
            if (affected != 1) {
                rollback(conn);
                return new ApiResult(false, "Book not found or invalid stock change");
            }

            commit(conn);
            return new ApiResult(true, null);
        } catch (Exception e) {
            rollback(conn);
            return new ApiResult(false, e.getMessage());
        }
    }

    @Override
    public ApiResult storeBook(List<Book> books) {
        if (books == null) {
            return new ApiResult(false, "Books is null");
        }

        Connection conn = connector.getConn();
        boolean reuseDenseId = shouldReuseDenseId();
        String sql = reuseDenseId
                ? "insert into `book` (`book_id`, `category`, `title`, `press`, `publish_year`, `author`, `price`, `stock`) values (?, ?, ?, ?, ?, ?, ?, ?)"
                : "insert into `book` (`category`, `title`, `press`, `publish_year`, `author`, `price`, `stock`) values (?, ?, ?, ?, ?, ?, ?)";

        try (PreparedStatement stmt = reuseDenseId
                ? conn.prepareStatement(sql)
                : conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            List<Integer> allocatedIds = reuseDenseId ? nextAvailableIds(conn, "book", "book_id", books.size()) : null;
            int idIndex = 0;

            for (Book book : books) {
                if (book == null) {
                    rollback(conn);
                    return new ApiResult(false, "Book is null");
                }

                int paramIndex = 1;
                if (reuseDenseId) {
                    stmt.setInt(paramIndex++, allocatedIds.get(idIndex++));
                }

                stmt.setString(paramIndex++, book.getCategory());
                stmt.setString(paramIndex++, book.getTitle());
                stmt.setString(paramIndex++, book.getPress());
                stmt.setInt(paramIndex++, book.getPublishYear());
                stmt.setString(paramIndex++, book.getAuthor());
                stmt.setDouble(paramIndex++, book.getPrice());
                stmt.setInt(paramIndex, book.getStock());
                stmt.addBatch();
            }

            int[] affected = stmt.executeBatch();
            for (int val : affected) {
                if (val == Statement.EXECUTE_FAILED) {
                    rollback(conn);
                    return new ApiResult(false, "Failed to batch insert books");
                }
            }

            if (reuseDenseId) {
                for (int i = 0; i < books.size(); i++) {
                    books.get(i).setBookId(allocatedIds.get(i));
                }
            } else {
                int idx = 0;
                try (ResultSet rs = stmt.getGeneratedKeys()) {
                    while (rs.next() && idx < books.size()) {
                        books.get(idx).setBookId(rs.getInt(1));
                        idx++;
                    }
                }

                if (idx != books.size()) {
                    rollback(conn);
                    return new ApiResult(false, "Failed to fetch generated ids for all books");
                }
            }

            commit(conn);
            return new ApiResult(true, null);
        } catch (Exception e) {
            rollback(conn);
            return new ApiResult(false, e.getMessage());
        }
    }

    @Override
    public ApiResult removeBook(int bookId) {
        Connection conn = connector.getConn();
        String sqlHasUnreturned = "select 1 from `borrow` where `book_id` = ? and `return_time` = 0 limit 1";
        String sqlDelete = "delete from `book` where `book_id` = ?";
        try (PreparedStatement checkStmt = conn.prepareStatement(sqlHasUnreturned);
             PreparedStatement deleteStmt = conn.prepareStatement(sqlDelete)) {

            checkStmt.setInt(1, bookId);
            try (ResultSet rs = checkStmt.executeQuery()) {
                if (rs.next()) {
                    rollback(conn);
                    return new ApiResult(false, "Book has unreturned borrow records");
                }
            }

            deleteStmt.setInt(1, bookId);
            int affected = deleteStmt.executeUpdate();
            if (affected != 1) {
                rollback(conn);
                return new ApiResult(false, "Book not found");
            }

            commit(conn);
            return new ApiResult(true, null);
        } catch (Exception e) {
            rollback(conn);
            return new ApiResult(false, e.getMessage());
        }
    }

    @Override
    public ApiResult modifyBookInfo(Book book) {
        if (book == null) {
            return new ApiResult(false, "Book is null");
        }

        Connection conn = connector.getConn();
        String sql = "update `book` set `category` = ?, `title` = ?, `press` = ?, `publish_year` = ?, `author` = ?, `price` = ? " +
                "where `book_id` = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, book.getCategory());
            stmt.setString(2, book.getTitle());
            stmt.setString(3, book.getPress());
            stmt.setInt(4, book.getPublishYear());
            stmt.setString(5, book.getAuthor());
            stmt.setDouble(6, book.getPrice());
            stmt.setInt(7, book.getBookId());

            int affected = stmt.executeUpdate();
            if (affected != 1) {
                rollback(conn);
                return new ApiResult(false, "Book not found or no change applied");
            }

            commit(conn);
            return new ApiResult(true, null);
        } catch (Exception e) {
            rollback(conn);
            return new ApiResult(false, e.getMessage());
        }
    }

    @Override
    public ApiResult queryBook(BookQueryConditions conditions) {
        if (conditions == null) {
            return new ApiResult(false, "Conditions is null");
        }

        Connection conn = connector.getConn();
        StringBuilder sql = new StringBuilder("select `book_id`, `category`, `title`, `press`, `publish_year`, `author`, `price`, `stock` from `book` where 1 = 1");
        List<Object> params = new ArrayList<>();

        if (conditions.getCategory() != null) {
            sql.append(" and `category` = ?");
            params.add(conditions.getCategory());
        }
        if (conditions.getTitle() != null) {
            sql.append(" and `title` like ?");
            params.add("%" + conditions.getTitle() + "%");
        }
        if (conditions.getPress() != null) {
            sql.append(" and `press` like ?");
            params.add("%" + conditions.getPress() + "%");
        }
        if (conditions.getMinPublishYear() != null) {
            sql.append(" and `publish_year` >= ?");
            params.add(conditions.getMinPublishYear());
        }
        if (conditions.getMaxPublishYear() != null) {
            sql.append(" and `publish_year` <= ?");
            params.add(conditions.getMaxPublishYear());
        }
        if (conditions.getAuthor() != null) {
            sql.append(" and `author` like ?");
            params.add("%" + conditions.getAuthor() + "%");
        }
        if (conditions.getMinPrice() != null) {
            sql.append(" and `price` >= ?");
            params.add(conditions.getMinPrice());
        }
        if (conditions.getMaxPrice() != null) {
            sql.append(" and `price` <= ?");
            params.add(conditions.getMaxPrice());
        }

        Book.SortColumn sortBy = conditions.getSortBy() == null ? Book.SortColumn.BOOK_ID : conditions.getSortBy();
        SortOrder sortOrder = conditions.getSortOrder() == null ? SortOrder.ASC : conditions.getSortOrder();
        sql.append(" order by `").append(sortBy.getValue()).append("` ").append(sortOrder.getValue()).append(", `book_id` asc");

        try (PreparedStatement stmt = conn.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                stmt.setObject(i + 1, params.get(i));
            }

            List<Book> books = new ArrayList<>();
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    Book book = new Book();
                    book.setBookId(rs.getInt("book_id"));
                    book.setCategory(rs.getString("category"));
                    book.setTitle(rs.getString("title"));
                    book.setPress(rs.getString("press"));
                    book.setPublishYear(rs.getInt("publish_year"));
                    book.setAuthor(rs.getString("author"));
                    book.setPrice(rs.getDouble("price"));
                    book.setStock(rs.getInt("stock"));
                    books.add(book);
                }
            }

            commit(conn);
            return new ApiResult(true, null, new BookQueryResults(books));
        } catch (Exception e) {
            rollback(conn);
            return new ApiResult(false, e.getMessage());
        }
    }

    @Override
    public ApiResult borrowBook(Borrow borrow) {
        if (borrow == null) {
            return new ApiResult(false, "Borrow is null");
        }

        Connection conn = connector.getConn();
        String sqlCheckCard = "select 1 from `card` where `card_id` = ? limit 1";
        String sqlCheckBook = "select 1 from `book` where `book_id` = ? limit 1";
        String sqlCheckBorrowed = "select 1 from `borrow` where `card_id` = ? and `book_id` = ? and `return_time` = 0 limit 1";
        String sqlDecStock = "update `book` set `stock` = `stock` - 1 where `book_id` = ? and `stock` > 0";
        String sqlInsertBorrow = "insert into `borrow` (`card_id`, `book_id`, `borrow_time`, `return_time`) values (?, ?, ?, 0)";

        try (PreparedStatement checkCardStmt = conn.prepareStatement(sqlCheckCard);
             PreparedStatement checkBookStmt = conn.prepareStatement(sqlCheckBook);
             PreparedStatement checkBorrowedStmt = conn.prepareStatement(sqlCheckBorrowed);
             PreparedStatement decStockStmt = conn.prepareStatement(sqlDecStock);
             PreparedStatement insertBorrowStmt = conn.prepareStatement(sqlInsertBorrow)) {

            checkCardStmt.setInt(1, borrow.getCardId());
            try (ResultSet rs = checkCardStmt.executeQuery()) {
                if (!rs.next()) {
                    rollback(conn);
                    return new ApiResult(false, "Card not found");
                }
            }

            checkBookStmt.setInt(1, borrow.getBookId());
            try (ResultSet rs = checkBookStmt.executeQuery()) {
                if (!rs.next()) {
                    rollback(conn);
                    return new ApiResult(false, "Book not found");
                }
            }

            checkBorrowedStmt.setInt(1, borrow.getCardId());
            checkBorrowedStmt.setInt(2, borrow.getBookId());
            try (ResultSet rs = checkBorrowedStmt.executeQuery()) {
                if (rs.next()) {
                    rollback(conn);
                    return new ApiResult(false, "Book already borrowed and not returned");
                }
            }

            decStockStmt.setInt(1, borrow.getBookId());
            int affected = decStockStmt.executeUpdate();
            if (affected != 1) {
                rollback(conn);
                return new ApiResult(false, "Insufficient stock");
            }

            insertBorrowStmt.setInt(1, borrow.getCardId());
            insertBorrowStmt.setInt(2, borrow.getBookId());
            insertBorrowStmt.setLong(3, borrow.getBorrowTime());
            int inserted = insertBorrowStmt.executeUpdate();
            if (inserted != 1) {
                rollback(conn);
                return new ApiResult(false, "Failed to create borrow record");
            }

            commit(conn);
            return new ApiResult(true, null);
        } catch (Exception e) {
            rollback(conn);
            return new ApiResult(false, e.getMessage());
        }
    }

    @Override
    public ApiResult returnBook(Borrow borrow) {
        if (borrow == null) {
            return new ApiResult(false, "Borrow is null");
        }

        Connection conn = connector.getConn();
        String sqlFindBorrow = "select `borrow_time` from `borrow` where `card_id` = ? and `book_id` = ? and `return_time` = 0 limit 1";
        String sqlUpdateBorrow = "update `borrow` set `return_time` = ? where `card_id` = ? and `book_id` = ? and `borrow_time` = ? and `return_time` = 0";
        String sqlIncStock = "update `book` set `stock` = `stock` + 1 where `book_id` = ?";

        try (PreparedStatement findBorrowStmt = conn.prepareStatement(sqlFindBorrow);
             PreparedStatement updateBorrowStmt = conn.prepareStatement(sqlUpdateBorrow);
             PreparedStatement incStockStmt = conn.prepareStatement(sqlIncStock)) {

            findBorrowStmt.setInt(1, borrow.getCardId());
            findBorrowStmt.setInt(2, borrow.getBookId());

            long borrowTime;
            try (ResultSet rs = findBorrowStmt.executeQuery()) {
                if (!rs.next()) {
                    rollback(conn);
                    return new ApiResult(false, "No active borrow record");
                }
                borrowTime = rs.getLong("borrow_time");
            }

            if (borrow.getReturnTime() <= borrowTime) {
                rollback(conn);
                return new ApiResult(false, "Invalid return time");
            }

            updateBorrowStmt.setLong(1, borrow.getReturnTime());
            updateBorrowStmt.setInt(2, borrow.getCardId());
            updateBorrowStmt.setInt(3, borrow.getBookId());
            updateBorrowStmt.setLong(4, borrowTime);
            int updated = updateBorrowStmt.executeUpdate();
            if (updated != 1) {
                rollback(conn);
                return new ApiResult(false, "Failed to update borrow record");
            }

            incStockStmt.setInt(1, borrow.getBookId());
            int affected = incStockStmt.executeUpdate();
            if (affected != 1) {
                rollback(conn);
                return new ApiResult(false, "Failed to restore stock");
            }

            commit(conn);
            return new ApiResult(true, null);
        } catch (Exception e) {
            rollback(conn);
            return new ApiResult(false, e.getMessage());
        }
    }

    @Override
    public ApiResult showBorrowHistory(int cardId) {
        Connection conn = connector.getConn();
        String sql = "select b.`card_id`, b.`book_id`, k.`category`, k.`title`, k.`press`, k.`publish_year`, " +
                "k.`author`, k.`price`, b.`borrow_time`, b.`return_time` " +
                "from `borrow` b join `book` k on b.`book_id` = k.`book_id` " +
                "where b.`card_id` = ? order by b.`borrow_time` desc, b.`book_id` asc";

        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, cardId);

            List<BorrowHistories.Item> items = new ArrayList<>();
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    BorrowHistories.Item item = new BorrowHistories.Item();
                    item.setCardId(rs.getInt("card_id"));
                    item.setBookId(rs.getInt("book_id"));
                    item.setCategory(rs.getString("category"));
                    item.setTitle(rs.getString("title"));
                    item.setPress(rs.getString("press"));
                    item.setPublishYear(rs.getInt("publish_year"));
                    item.setAuthor(rs.getString("author"));
                    item.setPrice(rs.getDouble("price"));
                    item.setBorrowTime(rs.getLong("borrow_time"));
                    item.setReturnTime(rs.getLong("return_time"));
                    items.add(item);
                }
            }

            commit(conn);
            return new ApiResult(true, null, new BorrowHistories(items));
        } catch (Exception e) {
            rollback(conn);
            return new ApiResult(false, e.getMessage());
        }
    }

    @Override
    public ApiResult registerCard(Card card) {
        if (card == null || card.getType() == null) {
            return new ApiResult(false, "Card is null or invalid");
        }

        Connection conn = connector.getConn();
        boolean reuseDenseId = shouldReuseDenseId();
        String sql = reuseDenseId
                ? "insert into `card` (`card_id`, `name`, `department`, `type`) values (?, ?, ?, ?)"
                : "insert into `card` (`name`, `department`, `type`) values (?, ?, ?)";

        try (PreparedStatement stmt = reuseDenseId
                ? conn.prepareStatement(sql)
                : conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            int paramIndex = 1;
            int nextCardId = -1;
            if (reuseDenseId) {
                nextCardId = nextAvailableId(conn, "card", "card_id");
                stmt.setInt(paramIndex++, nextCardId);
            }

            stmt.setString(paramIndex++, card.getName());
            stmt.setString(paramIndex++, card.getDepartment());
            stmt.setString(paramIndex, card.getType().getStr());

            int affected = stmt.executeUpdate();
            if (affected != 1) {
                rollback(conn);
                return new ApiResult(false, "Failed to insert card");
            }

            if (reuseDenseId) {
                card.setCardId(nextCardId);
            } else {
                try (ResultSet rs = stmt.getGeneratedKeys()) {
                    if (rs.next()) {
                        card.setCardId(rs.getInt(1));
                    } else {
                        rollback(conn);
                        return new ApiResult(false, "Failed to fetch generated card id");
                    }
                }
            }

            commit(conn);
            return new ApiResult(true, null);
        } catch (Exception e) {
            rollback(conn);
            return new ApiResult(false, e.getMessage());
        }
    }

    @Override
    public ApiResult removeCard(int cardId) {
        Connection conn = connector.getConn();
        String sqlHasUnreturned = "select 1 from `borrow` where `card_id` = ? and `return_time` = 0 limit 1";
        String sqlDelete = "delete from `card` where `card_id` = ?";
        try (PreparedStatement checkStmt = conn.prepareStatement(sqlHasUnreturned);
             PreparedStatement deleteStmt = conn.prepareStatement(sqlDelete)) {

            checkStmt.setInt(1, cardId);
            try (ResultSet rs = checkStmt.executeQuery()) {
                if (rs.next()) {
                    rollback(conn);
                    return new ApiResult(false, "Card has unreturned borrow records");
                }
            }

            deleteStmt.setInt(1, cardId);
            int affected = deleteStmt.executeUpdate();
            if (affected != 1) {
                rollback(conn);
                return new ApiResult(false, "Card not found");
            }

            commit(conn);
            return new ApiResult(true, null);
        } catch (Exception e) {
            rollback(conn);
            return new ApiResult(false, e.getMessage());
        }
    }

    @Override
    public ApiResult showCards() {
        Connection conn = connector.getConn();
        String sql = "select `card_id`, `name`, `department`, `type` from `card` order by `card_id` asc";
        try (PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {

            List<Card> cards = new ArrayList<>();
            while (rs.next()) {
                Card card = new Card();
                card.setCardId(rs.getInt("card_id"));
                card.setName(rs.getString("name"));
                card.setDepartment(rs.getString("department"));
                card.setType(Card.CardType.values(rs.getString("type")));
                cards.add(card);
            }

            commit(conn);
            return new ApiResult(true, null, new CardList(cards));
        } catch (Exception e) {
            rollback(conn);
            return new ApiResult(false, e.getMessage());
        }
    }

    @Override
    public ApiResult resetDatabase() {
        Connection conn = connector.getConn();
        try {
            Statement stmt = conn.createStatement();
            DBInitializer initializer = connector.getConf().getType().getDbInitializer();
            stmt.addBatch(initializer.sqlDropBorrow());
            stmt.addBatch(initializer.sqlDropBook());
            stmt.addBatch(initializer.sqlDropCard());
            stmt.addBatch(initializer.sqlCreateCard());
            stmt.addBatch(initializer.sqlCreateBook());
            stmt.addBatch(initializer.sqlCreateBorrow());
            stmt.executeBatch();
            commit(conn);
        } catch (Exception e) {
            rollback(conn);
            return new ApiResult(false, e.getMessage());
        }
        return new ApiResult(true, null);
    }

    private boolean shouldReuseDenseId() {
        return connector.getConf().getType() == DatabaseType.MYSQL;
    }

    private int nextAvailableId(Connection conn, String table, String idColumn) throws SQLException {
        List<Integer> ids = nextAvailableIds(conn, table, idColumn, 1);
        if (ids.isEmpty()) {
            throw new SQLException("Failed to allocate next id for " + table);
        }
        return ids.get(0);
    }

    private List<Integer> nextAvailableIds(Connection conn, String table, String idColumn, int count) throws SQLException {
        List<Integer> allocated = new ArrayList<>();
        if (count <= 0) {
            return allocated;
        }

        long maxId = 0;
        long rowCount = 0;
        String statsSql = "select ifnull(max(`" + idColumn + "`), 0) as `max_id`, count(*) as `cnt` from `" + table + "`";
        try (PreparedStatement stmt = conn.prepareStatement(statsSql);
             ResultSet rs = stmt.executeQuery()) {
            if (rs.next()) {
                maxId = rs.getLong("max_id");
                rowCount = rs.getLong("cnt");
            }
        }

        if (maxId == rowCount) {
            int start = (int) maxId + 1;
            for (int i = 0; i < count; i++) {
                allocated.add(start + i);
            }
            return allocated;
        }

        int expected = 1;
        String idSql = "select `" + idColumn + "` from `" + table + "` order by `" + idColumn + "` asc";
        try (PreparedStatement stmt = conn.prepareStatement(idSql);
             ResultSet rs = stmt.executeQuery()) {
            while (rs.next() && allocated.size() < count) {
                int current = rs.getInt(1);
                while (expected < current && allocated.size() < count) {
                    allocated.add(expected);
                    expected++;
                }
                if (current >= expected) {
                    expected = current + 1;
                }
            }
        }

        while (allocated.size() < count) {
            allocated.add(expected);
            expected++;
        }

        return allocated;
    }

    private void rollback(Connection conn) {
        try {
            conn.rollback();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void commit(Connection conn) {
        try {
            conn.commit();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }


}

package com.glowandwick.inventory;

import static org.junit.jupiter.api.Assertions.*;

import com.glowandwick.checkout.CheckoutModels.Line;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

class ReservationTest {
    JdbcTemplate db;
    ReservationService inventory;
    TransactionTemplate tx;
    UUID order;
    Line item = new Line(1, 1, "Amber", "Classic", 1, new BigDecimal("1000.00"), true);

    @BeforeEach
    void setup() {
        var source = new DriverManagerDataSource(
                "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1", "sa", "");
        db = new JdbcTemplate(source);
        tx = new TransactionTemplate(new DataSourceTransactionManager(source));
        inventory = new ReservationService(db);
        db.execute(
                "create table inventory(variant_id bigint primary key, stock int not null, reserved int not null check(reserved between 0 and stock))");
        db.execute(
                "create table inventory_transactions(variant_id bigint, order_id uuid, stock_delta int, reserved_delta int, reason text)");
        db.execute("create table orders(id uuid primary key, stock_state text)");
        db.execute("create table order_items(order_id uuid, variant_id bigint, quantity int)");
        order = UUID.randomUUID();
        db.update("insert into orders values (?, 'RESERVED')", order);
        db.update("insert into order_items values (?,1,1)", order);
        db.update("insert into inventory values (1,1,0)");
    }

    @Test
    void concurrentBuyersCannotBothReserveLastUnit() throws Exception {
        var gate = new CountDownLatch(1);
        Callable<Boolean> reserve = () -> {
            gate.await();
            try {
                tx.executeWithoutResult(status -> inventory.reserve(UUID.randomUUID(), item));
                return true;
            } catch (ResponseStatusException error) {
                assertEquals(409, error.getStatusCode().value());
                return false;
            }
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(reserve);
            var second = pool.submit(reserve);
            gate.countDown();
            assertNotEquals(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
        }
        assertEquals(1, db.queryForObject("select reserved from inventory", Integer.class));
        assertEquals(1, db.queryForObject("select count(*) from inventory_transactions", Integer.class));
    }

    @Test
    void deliveryConsumesReservationOnlyOnce() {
        tx.executeWithoutResult(status -> inventory.reserve(order, item));
        tx.executeWithoutResult(status -> inventory.settle(order, true));
        tx.executeWithoutResult(status -> inventory.settle(order, true));
        assertEquals(0, db.queryForObject("select stock from inventory", Integer.class));
        assertEquals(0, db.queryForObject("select reserved from inventory", Integer.class));
        assertEquals(2, db.queryForObject("select count(*) from inventory_transactions", Integer.class));
    }

    @Test
    void cancellationReturnsAvailableStockAndRetainsOnHandCount() {
        tx.executeWithoutResult(status -> inventory.reserve(order, item));
        tx.executeWithoutResult(status -> inventory.settle(order, false));
        assertEquals(1, db.queryForObject("select stock-reserved from inventory", Integer.class));
        assertEquals("RELEASED", db.queryForObject("select stock_state from orders", String.class));
    }

    @Test
    void laterLineFailureRollsBackStockAndLedger() {
        assertThrows(
                ResponseStatusException.class,
                () -> tx.executeWithoutResult(status -> {
                    inventory.reserve(order, item);
                    inventory.reserve(order, item);
                }));
        assertEquals(0, db.queryForObject("select reserved from inventory", Integer.class));
        assertEquals(0, db.queryForObject("select count(*) from inventory_transactions", Integer.class));
    }
}

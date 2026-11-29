package com.global.ct.frameinventory;

import jakarta.annotation.PreDestroy;
import java.sql.SQLException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.sql.DataSource;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

@Component("db")
class DatabaseReadinessIndicator implements HealthIndicator {

    private final DataSource dataSource;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().daemon().name("database-readiness").factory());
    private Future<Health> inFlight;

    DatabaseReadinessIndicator(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public Health health() {
        try {
            return check().get(3, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return Health.down().build();
        } catch (ExecutionException | TimeoutException exception) {
            return Health.down().build();
        }
    }

    private synchronized Future<Health> check() {
        // Share an outstanding pool acquisition across overlapping probes.
        if (inFlight == null || inFlight.isDone()) {
            inFlight = worker.submit(this::checkDatabase);
        }
        return inFlight;
    }

    private Health checkDatabase() {
        try (var connection = dataSource.getConnection()) {
            return connection.isValid(1) ? Health.up().build() : Health.down().build();
        } catch (SQLException exception) {
            return Health.down().build();
        }
    }

    @PreDestroy
    void close() {
        worker.shutdownNow();
    }
}

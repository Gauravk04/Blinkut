package com.blinkut.common.data;

import static org.assertj.core.api.Assertions.assertThat;

import com.blinkut.common.test.Concurrently;
import com.blinkut.common.test.PostgresTestConfiguration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest(properties = "blinkut.security.jwt-secret=test-secret-that-is-at-least-32-bytes-long")
@Import(PostgresTestConfiguration.class)
class StateTransitionsTest {
    @SpringBootApplication
    static class App {}

    enum Status { NEW, DONE }

    enum Jobs implements StateTable {
        JOB;

        @Override
        public String tableName() {
            return "job";
        }
    }

    @Autowired StateTransitions transitions;
    @Autowired JdbcClient jdbc;

    @Test
    void onlyOneOfManyCompetingChangesWins() {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO job (id, status) VALUES (:id, 'NEW')").param("id", id).update();

        var results = Concurrently.run(20,
                i -> () -> transitions.move(Jobs.JOB, id, Status.NEW, Status.DONE));

        assertThat(results).filteredOn(won -> won).hasSize(1);
    }
}

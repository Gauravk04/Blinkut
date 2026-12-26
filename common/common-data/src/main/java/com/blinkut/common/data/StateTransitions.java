package com.blinkut.common.data;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Changes a status only if it is still the expected one, so of two competing changes one wins. */
public class StateTransitions {
    private final JdbcClient jdbc;

    public StateTransitions(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public <S extends Enum<S>> boolean move(StateTable table, UUID id, S from, S to) {
        return jdbc.sql("UPDATE " + table.tableName()
                        + " SET status = :to, updated_at = now() WHERE id = :id AND status = :from")
                .param("to", to.name())
                .param("id", id)
                .param("from", from.name())
                .update() == 1;
    }
}

package com.global.ct.frameinventory.frame;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.global.ct.frameinventory.MariaDbIntegrationTest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.orm.jpa.HibernatePropertiesCustomizer;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
@Import(FrameHistoryTransactionIntegrationTest.SqlCaptureConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class FrameHistoryTransactionIntegrationTest extends MariaDbIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactions;

    @Autowired
    private SqlCapture sql;

    @Test
    void commitsOneEditAndItsMatchingHistoryRow(CapturedOutput output) throws Exception {
        CreatedFrame frame = createFrame();
        assertState(frame, "Original", 0, 1);

        String privateDescription = "private-frame-description-for-log-check";
        edit(frame, privateDescription).andExpect(status().isOk());

        assertState(frame, privateDescription, 1, 2);
        mvc.perform(get(frame.path() + "/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].frameVersion").value(1))
                .andExpect(jsonPath("$.items[0].actor").value("frame-editor"))
                .andExpect(jsonPath("$.items[0].fieldChanges.length()").value(1))
                .andExpect(jsonPath("$.items[0].fieldChanges[0].from").value("Original"))
                .andExpect(jsonPath("$.items[0].fieldChanges[0].to").value(privateDescription));
        var events = changeLogs(output);
        assertThat(events).hasSize(2);
        var edit = json.readTree(events.getLast());
        assertThat(edit.path("log").path("level").asText()).isEqualTo("INFO");
        assertThat(edit.path("frameId").asLong()).isEqualTo(frame.id());
        assertThat(edit.path("version").asLong()).isEqualTo(1);
        assertThat(edit.path("changedFields")).containsExactly(json.getNodeFactory().textNode("description"));
        assertThat(output.getAll()).doesNotContain(privateDescription);
    }

    @Test
    void rollsBackTheEditAndFlushedHistoryOnFailure(CapturedOutput output) throws Exception {
        CreatedFrame frame = createFrame();
        StoredState original = readState(frame);
        TransactionTemplate transaction = new TransactionTemplate(transactions);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        TransactionTemplate observer = new TransactionTemplate(transactions);
        observer.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            try {
                edit(frame, "Uncommitted").andExpect(status().isOk());
            } catch (Exception exception) {
                throw new AssertionError("The edit must succeed before injecting the failure", exception);
            }
            assertState(frame, "Uncommitted", 1, 2);
            StoredState committed = observer.execute(ignored -> readState(frame));
            assertThat(committed).isEqualTo(original);
            throw new ForcedRollback();
        })).isExactlyInstanceOf(ForcedRollback.class);

        assertThat(readState(frame)).isEqualTo(original);
        assertState(frame, "Original", 0, 1);
        assertThat(changeLogs(output)).hasSize(1);
    }

    private static List<String> changeLogs(CapturedOutput output) {
        return output.getAll().lines().filter(line -> line.contains("\"message\":\"Frame changed\"")).toList();
    }

    @Test
    void executesOnlyReadsForANoOpEdit() throws Exception {
        CreatedFrame frame = createFrame();
        StoredState original = readState(frame);
        List<String> statements = new ArrayList<>();

        sql.statements.set(statements);
        try {
            edit(frame, "Original").andExpect(status().isOk()).andExpect(jsonPath("$.version").value(0));
        } finally {
            sql.statements.remove();
        }

        assertThat(statements).isNotEmpty().allSatisfy(statement ->
                assertThat(statement.stripLeading().toLowerCase(Locale.ROOT)).startsWith("select "));
        assertThat(readState(frame)).isEqualTo(original);
        assertState(frame, "Original", 0, 1);
    }

    private CreatedFrame createFrame() throws Exception {
        var response = mvc.perform(post("/api/frames")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"DRAFT","description":"Original"}
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse();
        return new CreatedFrame(json.readTree(response.getContentAsString()).get("frameId").longValue(),
                response.getHeader(HttpHeaders.LOCATION), response.getHeader(HttpHeaders.ETAG));
    }

    private ResultActions edit(CreatedFrame frame, String description) throws Exception {
        return mvc.perform(put(frame.path())
                .header(HttpHeaders.IF_MATCH, frame.tag())
                .header("X-User", "frame-editor")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"status":"DRAFT","description":"%s","location":{},"format":{},
                         "commercial":{},"externalReferences":[]}
                        """.formatted(description)));
    }

    private void assertState(CreatedFrame frame, String description, long version, int historyCount) {
        assertThat(readState(frame)).satisfies(state -> {
            assertThat(state.description()).isEqualTo(description);
            assertThat(state.version()).isEqualTo(version);
            assertThat(state.historyCount()).isEqualTo(historyCount);
            assertThat(state.lastAuditVersion()).isEqualTo(version);
        });
    }

    private StoredState readState(CreatedFrame frame) {
        return jdbc.queryForObject("""
                SELECT f.description, f.version, f.updated_at,
                       COUNT(c.id) AS history_count, MAX(c.frame_version) AS last_audit_version
                FROM frame f
                LEFT JOIN frame_change c ON c.frame_pk = f.id
                WHERE f.frame_id = ?
                GROUP BY f.id, f.description, f.version, f.updated_at
                """, (row, index) -> new StoredState(
                        row.getString("description"), row.getLong("version"), row.getTimestamp("updated_at").toInstant(),
                        row.getInt("history_count"), row.getObject("last_audit_version", Long.class)), frame.id());
    }

    private record CreatedFrame(long id, String path, String tag) {
    }

    private record StoredState(String description, long version, Instant updatedAt, int historyCount,
            Long lastAuditVersion) {
    }

    private static final class ForcedRollback extends RuntimeException {
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class SqlCaptureConfiguration {

        @Bean
        SqlCapture sqlCapture() {
            return new SqlCapture();
        }

        @Bean
        HibernatePropertiesCustomizer statementInspector(SqlCapture capture) {
            return properties -> properties.put(AvailableSettings.STATEMENT_INSPECTOR, capture);
        }
    }

    private static final class SqlCapture implements StatementInspector {
        private final ThreadLocal<List<String>> statements = new ThreadLocal<>();

        @Override
        public String inspect(String statement) {
            List<String> active = statements.get();
            if (active != null) {
                active.add(statement);
            }
            return statement;
        }
    }
}

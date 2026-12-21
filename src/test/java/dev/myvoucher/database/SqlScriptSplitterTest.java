package dev.myvoucher.database;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SqlScriptSplitterTest {

    @Test
    void splitsStatementsWhileIgnoringCommentsAndQuotedSemicolons() {
        String script = """
                -- line comment with ;
                CREATE TABLE "semi;table" (value TEXT DEFAULT 'a;b');
                /* block comment ; */
                INSERT INTO "semi;table" VALUES ('it''s;fine');
                """;

        List<String> statements = SqlScriptSplitter.split(script);

        assertEquals(2, statements.size());
        assertTrue(statements.get(0).contains("CREATE TABLE \"semi;table\""));
        assertTrue(statements.get(0).contains("'a;b'"));
        assertFalse(statements.get(0).contains("line comment"));
        assertTrue(statements.get(1).startsWith("INSERT INTO"));
        assertTrue(statements.get(1).contains("'it''s;fine'"));
    }

    @Test
    void ignoresEmptyStatementsAndTrailingComments() {
        assertEquals(List.of(), SqlScriptSplitter.split(" ; -- nothing\n /* still nothing */ "));
        assertEquals(List.of("SELECT 1"), SqlScriptSplitter.split("SELECT 1; -- tail"));
    }

    @Test
    void rejectsUnterminatedQuotesOrComments() {
        assertThrows(IllegalArgumentException.class, () -> SqlScriptSplitter.split("SELECT 'unterminated"));
        assertThrows(IllegalArgumentException.class, () -> SqlScriptSplitter.split("SELECT 1 /* open"));
    }
}

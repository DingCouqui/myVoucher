package dev.myvoucher.database;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Splits a small SQL script into individual statements while respecting comments and quoted values.
 * Migrations must not contain triggers or other statements whose bodies include unquoted semicolons.
 */
final class SqlScriptSplitter {

    private SqlScriptSplitter() {
    }

    static List<String> split(String script) {
        Objects.requireNonNull(script, "script");
        List<String> statements = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean singleQuote = false;
        boolean doubleQuote = false;
        boolean lineComment = false;
        boolean blockComment = false;

        for (int i = 0; i < script.length(); i++) {
            char c = script.charAt(i);
            if (lineComment) {
                if (c == '\n') {
                    lineComment = false;
                    current.append('\n');
                }
                continue;
            }
            if (blockComment) {
                if (c == '*' && i + 1 < script.length() && script.charAt(i + 1) == '/') {
                    blockComment = false;
                    i++;
                }
                continue;
            }
            if (singleQuote) {
                current.append(c);
                if (c == '\'') {
                    if (i + 1 < script.length() && script.charAt(i + 1) == '\'') {
                        current.append('\'');
                        i++;
                    } else {
                        singleQuote = false;
                    }
                }
                continue;
            }
            if (doubleQuote) {
                current.append(c);
                if (c == '"') {
                    if (i + 1 < script.length() && script.charAt(i + 1) == '"') {
                        current.append('"');
                        i++;
                    } else {
                        doubleQuote = false;
                    }
                }
                continue;
            }
            if (c == '-' && i + 1 < script.length() && script.charAt(i + 1) == '-') {
                lineComment = true;
                i++;
                continue;
            }
            if (c == '/' && i + 1 < script.length() && script.charAt(i + 1) == '*') {
                blockComment = true;
                i++;
                continue;
            }
            if (c == '\'') {
                singleQuote = true;
                current.append(c);
                continue;
            }
            if (c == '"') {
                doubleQuote = true;
                current.append(c);
                continue;
            }
            if (c == ';') {
                addStatement(statements, current);
                current.setLength(0);
                continue;
            }
            current.append(c);
        }

        if (singleQuote || doubleQuote || blockComment) {
            throw new IllegalArgumentException("Unterminated quote or block comment in SQL script");
        }
        addStatement(statements, current);
        return List.copyOf(statements);
    }

    private static void addStatement(List<String> statements, StringBuilder current) {
        String statement = current.toString().trim();
        if (!statement.isEmpty()) {
            statements.add(statement);
        }
    }
}

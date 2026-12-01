package com.devsphere.ax.gate;

import java.util.HashSet;
import java.util.Set;

/** Finds the lines of a Java source that hold code, so comment, blank and import edits are not scored. */
final class CodeLines {
    private CodeLines() {}

    static Lines of(String source) {
        Set<Integer> code = new HashSet<>();
        StringBuilder[] text = {new StringBuilder()};
        int line = 1;
        int state = 0; // 0 code, 1 line comment, 2 block comment, 3 string, 4 char, 5 text block
        Set<Integer> braceOnly = new HashSet<>();
        for (int i = 0; i <= source.length(); i++) {
            char c = i < source.length() ? source.charAt(i) : '\n';
            char next = i + 1 < source.length() ? source.charAt(i + 1) : '\0';
            if (c == '\n') {
                String trimmed = text[0].toString().trim();
                if (trimmed.startsWith("import ") || trimmed.startsWith("package ")) code.remove(line);
                else if (!trimmed.isEmpty() && trimmed.matches("[{};\\s]+")) braceOnly.add(line);
                if (state == 1 || state == 3 || state == 4) state = 0;
                if (state == 5) code.add(line);
                text[0].setLength(0);
                line++;
                continue;
            }
            switch (state) {
                case 0 -> {
                    if (c == '/' && next == '/') { state = 1; i++; }
                    else if (c == '/' && next == '*') { state = 2; i++; }
                    else {
                        if (!Character.isWhitespace(c)) code.add(line);
                        text[0].append(c);
                        if (c == '"') {
                            if (next == '"' && i + 2 < source.length() && source.charAt(i + 2) == '"') { state = 5; i += 2; }
                            else state = 3;
                        } else if (c == '\'') state = 4;
                    }
                }
                case 2 -> {
                    if (c == '*' && next == '/') { state = 0; i++; }
                }
                case 3, 4 -> {
                    text[0].append(c);
                    if (c == '\\' && next != '\n') i++;
                    else if (c == (state == 3 ? '"' : '\'')) state = 0;
                }
                case 5 -> {
                    code.add(line);
                    if (c == '\\' && next != '\n') i++;
                    else if (c == '"' && next == '"' && i + 2 < source.length() && source.charAt(i + 2) == '"') { state = 0; i += 2; }
                }
                default -> { }
            }
        }
        return new Lines(code, braceOnly);
    }

    record Lines(Set<Integer> code, Set<Integer> braceOnly) {}
}

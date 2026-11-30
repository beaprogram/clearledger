package com.clearledger;

import java.nio.*;
import java.nio.charset.*;
import java.util.*;

/** Small strict RFC 4180 reader; malformed quotes and uneven rows fail before writes. */
final class Csv {
  static List<List<String>> parse(byte[] bytes) {
    String text;
    try {
      text =
          StandardCharsets.UTF_8
              .newDecoder()
              .onMalformedInput(CodingErrorAction.REPORT)
              .decode(ByteBuffer.wrap(bytes))
              .toString();
    } catch (CharacterCodingException e) {
      throw new IllegalArgumentException("CSV must be valid UTF-8");
    }
    if (text.startsWith("\uFEFF")) text = text.substring(1);
    List<List<String>> rows = new ArrayList<>();
    List<String> row = new ArrayList<>();
    var cell = new StringBuilder();
    boolean quoted = false, closed = false;
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      if (quoted) {
        if (c == '"') {
          if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
            cell.append('"');
            i++;
          } else {
            quoted = false;
            closed = true;
          }
        } else cell.append(c);
      } else if (c == '"') {
        if (!cell.isEmpty() || closed)
          throw new IllegalArgumentException("Unexpected quote in CSV");
        quoted = true;
      } else if (c == ',' || c == '\n' || c == '\r') {
        row.add(cell.toString());
        cell.setLength(0);
        closed = false;
        if (c != ',') {
          if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
          rows.add(List.copyOf(row));
          row.clear();
        }
      } else {
        if (closed) throw new IllegalArgumentException("Text after closing CSV quote");
        cell.append(c);
      }
    }
    if (quoted) throw new IllegalArgumentException("Unclosed quote in CSV");
    if (!row.isEmpty() || !cell.isEmpty() || closed) {
      row.add(cell.toString());
      rows.add(List.copyOf(row));
    }
    if (rows.size() < 2 || rows.size() > 5001)
      throw new IllegalArgumentException("CSV must contain 1–5,000 data rows");
    int width = rows.getFirst().size();
    for (int i = 1; i < rows.size(); i++)
      if (rows.get(i).size() != width)
        throw new IllegalArgumentException("Incorrect column count on row " + (i + 1));
    return rows;
  }
}

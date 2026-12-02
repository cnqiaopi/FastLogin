/*
 * SPDX-License-Identifier: MIT
 *
 * The MIT License (MIT)
 *
 * Copyright (c) 2015-2024 games647 and contributors
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */
package mistral.fastlogin.core.shared;

import org.yaml.snakeyaml.DumperOptions.FlowStyle;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;

import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

final class MistralConfigUpdater {

    private final Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
    private final String source;
    private final String lineBreak;
    private final TreeMap<Integer, String> insertions = new TreeMap<>();

    private MistralConfigUpdater(String source) {
        this.source = source;
        this.lineBreak = source.contains("\r\n") ? "\r\n" : "\n";
    }

    static boolean addMissing(Path file, String bundled) throws IOException {
        Path target = file.toRealPath();
        byte[] saved = Files.readAllBytes(target);
        String source = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(saved)).toString();
        String merged = new MistralConfigUpdater(source).merge(bundled);
        if (merged.equals(source)) {
            return false;
        }

        Path temporary = Files.createTempFile(target.getParent(), ".fastlogin-config-", ".tmp");
        try {
            Files.copy(target, temporary, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
            Files.write(temporary, merged.getBytes(StandardCharsets.UTF_8));
            if (!Arrays.equals(saved, Files.readAllBytes(target))) {
                throw new IOException("Config changed while adding options");
            }
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
        return true;
    }

    private String merge(String bundled) throws IOException {
        Map<?, ?> defaults = readMapping(bundled);
        Map<?, ?> current = readMapping(source);
        // Use the parsed maps for values and the YAML nodes for positions in the original text.
        Node root = yaml.compose(new StringReader(source));
        Map<?, ?> expected;
        if (root instanceof MappingNode) {
            expected = collect((MappingNode) root, null, current, defaults);
        } else if (root == null && current.isEmpty() && !defaults.isEmpty()) {
            expected = defaults;
            insertions.put(source.length(), block(defaults, 0, endsOnNewLine(source)));
        } else {
            return source;
        }

        if (insertions.isEmpty()) {
            return source;
        }

        StringBuilder result = new StringBuilder(source);
        insertions.descendingMap().forEach((offset, addition) -> result.insert(offset.intValue(), addition));
        String merged = result.toString();
        // Newlines and indentation can change YAML values, even when original characters stay untouched.
        if (!expected.equals(readMapping(merged))) {
            throw new IOException("Config addition would change existing values");
        }
        return merged;
    }

    private Map<?, ?> readMapping(String source) throws IOException {
        Object result = yaml.load(source);
        if (result == null) {
            return Collections.emptyMap();
        }
        if (!(result instanceof Map)) {
            throw new IOException("FastLogin config must be a YAML mapping");
        }
        return (Map<?, ?>) result;
    }

    private Map<?, ?> collect(MappingNode node, ScalarNode key, Map<?, ?> current, Map<?, ?> defaults) {
        Map<Object, Object> missing = new LinkedHashMap<>();
        defaults.forEach((name, value) -> {
            if (!current.containsKey(name)) {
                missing.put(name, value);
            }
        });

        Map<Object, Object> expected = new LinkedHashMap<>(current);
        if (!missing.isEmpty() && insert(node, key, missing)) {
            expected.putAll(missing);
        }

        for (NodeTuple entry : node.getValue()) {
            if (entry.getKeyNode() instanceof ScalarNode && entry.getValueNode() instanceof MappingNode
                    && entry.getValueNode().getAnchor() == null) {
                ScalarNode entryKey = (ScalarNode) entry.getKeyNode();
                String name = entryKey.getValue();
                Object existing = current.get(name);
                Object fallback = defaults.get(name);
                if (existing instanceof Map && fallback instanceof Map) {
                    expected.put(name, collect((MappingNode) entry.getValueNode(), entryKey,
                            (Map<?, ?>) existing, (Map<?, ?>) fallback));
                }
            }
        }
        return expected;
    }

    private boolean insert(MappingNode node, ScalarNode key, Map<?, ?> missing) {
        if (node.getFlowStyle() == FlowStyle.FLOW) {
            int opening = source.offsetByCodePoints(0, node.getStartMark().getIndex());
            if (source.charAt(opening) != '{') {
                return false;
            }
            String rendered = yaml.dumpAs(missing, null, FlowStyle.FLOW).trim();
            String entries = rendered.substring(1, rendered.length() - 1).replace("\n", lineBreak);
            insertions.put(opening + 1, entries + (node.getValue().isEmpty() ? "" : ", "));
        } else if (key == null) {
            int end = source.offsetByCodePoints(0, node.getEndMark().getIndex());
            int indent = node.getValue().get(0).getKeyNode().getStartMark().getColumn();
            insertions.put(end, block(missing, indent, endsOnNewLine(source.substring(0, end))));
        } else {
            int start = source.offsetByCodePoints(0, key.getEndMark().getIndex());
            // Insert after the section header so comments above existing fields stay with those fields.
            int nextLine = source.indexOf('\n', start) + 1;
            int firstChild = source.offsetByCodePoints(0, node.getStartMark().getIndex());
            if (nextLine == 0 || nextLine > firstChild) {
                return false;
            }
            int indent = node.getValue().get(0).getKeyNode().getStartMark().getColumn();
            insertions.put(nextLine, block(missing, indent, true));
        }
        return true;
    }

    private static boolean endsOnNewLine(String source) {
        return source.isEmpty() || source.endsWith("\n");
    }

    private String block(Map<?, ?> values, int indent, boolean startOfLine) {
        char[] spaces = new char[indent];
        Arrays.fill(spaces, ' ');
        String padding = new String(spaces);
        StringBuilder block = new StringBuilder(startOfLine ? "" : lineBreak);
        for (String line : yaml.dumpAs(values, null, FlowStyle.BLOCK).split("\n")) {
            block.append(padding).append(line).append(lineBreak);
        }
        return block.toString();
    }
}

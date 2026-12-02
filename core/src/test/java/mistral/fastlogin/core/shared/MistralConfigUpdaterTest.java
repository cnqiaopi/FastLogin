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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MistralConfigUpdaterTest {

    @TempDir
    Path directory;

    @Test
    void addsMissingSettingsWithoutRewritingExistingConfig() throws IOException {
        String original = "# Keep my comments\r\npremiumUuid: true # explicitly set\r\n"
                + "anti-bot: # nested settings\r\n  # Keep this, too\r\n  enabled: false\r\n"
                + "custom: ['local', 'values']\r\nplaceholder: null\r\n";
        String defaults = "premiumUuid: false\nanti-bot:\n  enabled: true\n  connections: 600\n"
                + "placeholder: bundled\npreserveOfflineUuid: true\n";
        Path file = config(original);

        assertTrue(MistralConfigUpdater.addMissing(file, defaults));
        String merged = new String(Files.readAllBytes(file), UTF_8);
        assertEquals(original.replace("  # Keep this, too", "  connections: 600\r\n  # Keep this, too")
                + "preserveOfflineUuid: true\r\n", merged);
        assertFalse(MistralConfigUpdater.addMissing(file, defaults));
        assertEquals(merged, new String(Files.readAllBytes(file), UTF_8));
    }

    @Test
    void respectsExplicitFalseAndQuotedKeys() throws IOException {
        String original = "'preserveOfflineUuid': false # opt out\n";
        Path file = config(original);

        assertFalse(MistralConfigUpdater.addMissing(file, "preserveOfflineUuid: true\n"));
        assertEquals(original, new String(Files.readAllBytes(file), UTF_8));
    }

    @Test
    void updatesFlowMappingAndPreservesTheDocumentEnd() throws IOException {
        String original = "---\nanti-bot: {enabled: false}\n... # end of settings\n";
        String defaults = "anti-bot:\n  enabled: true\n  connections: 600\npreserveOfflineUuid: true\n";
        Path file = config(original);

        assertTrue(MistralConfigUpdater.addMissing(file, defaults));
        assertEquals("---\nanti-bot: {connections: 600, enabled: false}\npreserveOfflineUuid: true\n"
                + "... # end of settings\n", new String(Files.readAllBytes(file), UTF_8));
    }

    @Test
    void leavesFileAloneIfInsertionWouldChangeABlockString() throws IOException {
        String original = "description: |+\n  a";
        Path file = config(original);

        assertThrows(IOException.class, () -> MistralConfigUpdater.addMissing(file, "preserveOfflineUuid: true\n"));
        assertEquals(original, new String(Files.readAllBytes(file), UTF_8));
    }

    private Path config(String contents) throws IOException {
        return Files.write(directory.resolve("config.yml"), contents.getBytes(UTF_8));
    }
}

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
package mistral.fastlogin.core.storage;

import com.github.games647.craftapi.UUIDAdapter;
import com.zaxxer.hikari.HikariConfig;
import mistral.fastlogin.core.shared.MistralPlatformPlugin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MistralStoredUuidTest {

    @TempDir
    Path folder;

    @Test
    void legacyRowRetainsBothUuidsThroughRestartAndLaterSaves() throws Exception {
        String file = folder.resolve("legacy.db").toString();
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + file);
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE premium (UserID INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "UUID CHAR(36), Name VARCHAR(16) NOT NULL UNIQUE, Premium BOOLEAN NOT NULL, "
                    + "LastIp VARCHAR(255) NOT NULL, LastLogin TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, "
                    + "Floodgate INTEGER(3))");
            statement.executeUpdate("INSERT INTO premium (Name, Premium, LastIp, Floodgate) "
                    + "VALUES ('Veteran', 0, '127.0.0.1', 0)");
        }

        UUID offlineUuid = UUIDAdapter.generateOfflineId("Veteran");
        UUID premiumUuid = UUID.randomUUID();
        MistralPlatformPlugin<?> plugin = mock(MistralPlatformPlugin.class);
        when(plugin.getLog()).thenReturn(mock(Logger.class));
        when(plugin.getName()).thenReturn("FastLoginTest");
        when(plugin.getPluginFolder()).thenReturn(folder);

        try (MistralSQLiteStorage storage = new MistralSQLiteStorage(plugin, file, new HikariConfig())) {
            storage.createTables();
            MistralStoredProfile oldCopy = storage.loadProfile("Veteran");
            assertNull(oldCopy.getPreservedOfflineUuid());

            MistralStoredProfile upgrading = storage.loadProfile("Veteran");
            upgrading.setPreservedOfflineUuid(offlineUuid);
            upgrading.setOnlinemodePreferred(true);
            storage.save(upgrading);

            oldCopy.setId(premiumUuid);
            oldCopy.setOnlinemodePreferred(true);
            storage.save(oldCopy);

            oldCopy.setId(null);
            oldCopy.setOnlinemodePreferred(false);
            storage.saveOfflineLogin(oldCopy);

            MistralStoredProfile newPlayer = storage.loadProfile("NewPlayer");
            newPlayer.setId(UUID.randomUUID());
            newPlayer.setOnlinemodePreferred(true);
            storage.save(newPlayer);
        }

        try (MistralSQLiteStorage storage = new MistralSQLiteStorage(plugin, file, new HikariConfig())) {
            storage.createTables();
            MistralStoredProfile migrated = storage.loadProfile(premiumUuid);
            assertEquals(offlineUuid, migrated.getPreservedOfflineUuid());
            assertEquals(premiumUuid, migrated.getId());
            assertTrue(migrated.isOnlinemodePreferred());
            assertNull(storage.loadProfile(offlineUuid));
            MistralStoredProfile newPlayer = storage.loadProfile("NewPlayer");
            assertTrue(newPlayer.isExistingPlayer());
            assertNull(newPlayer.getPreservedOfflineUuid());
        }
    }
}

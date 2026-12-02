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
package mistral.fastlogin.bungee.listener;

import com.github.games647.craftapi.UUIDAdapter;
import mistral.fastlogin.bungee.MistralBungeeLoginSession;
import mistral.fastlogin.bungee.MistralFastLoginBungee;
import mistral.fastlogin.bungee.task.MistralAsyncPremiumCheck;
import mistral.fastlogin.bungee.task.MistralAsyncToggleMessage;
import mistral.fastlogin.core.antibot.MistralAntiBotService;
import mistral.fastlogin.core.antibot.MistralAntiBotService.MistralAction;
import mistral.fastlogin.core.shared.MistralFastLoginCore;
import mistral.fastlogin.core.shared.MistralFloodgateState;
import mistral.fastlogin.core.storage.MistralSQLStorage;
import mistral.fastlogin.core.storage.MistralStoredProfile;
import net.md_5.bungee.BungeeCord;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.connection.PendingConnection;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.event.LoginEvent;
import net.md_5.bungee.api.event.PreLoginEvent;
import net.md_5.bungee.api.plugin.PluginManager;
import net.md_5.bungee.conf.Configuration;
import net.md_5.bungee.connection.InitialHandler;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.net.InetSocketAddress;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MistralUuidUpgradeTest {

    private static final String ORIGINAL_NAME = "OldPlayer";
    private static final UUID ORIGINAL_UUID = UUIDAdapter.generateOfflineId(ORIGINAL_NAME);

    private final MistralFastLoginBungee plugin = mock(MistralFastLoginBungee.class);
    private final MistralSQLStorage storage = mock(MistralSQLStorage.class);
    private final MistralFastLoginCore<ProxiedPlayer, CommandSender, MistralFastLoginBungee> core = mockCore();
    private final net.md_5.bungee.config.Configuration config = new net.md_5.bungee.config.Configuration();
    private final MistralAntiBotService antiBot = mock(MistralAntiBotService.class);

    MistralUuidUpgradeTest() {
        when(plugin.getSession()).thenReturn(new ConcurrentHashMap<>());
        when(plugin.getLog()).thenReturn(mock(Logger.class));
        when(plugin.getCore()).thenReturn(core);
        when(plugin.isPreservingOfflineUuids()).thenReturn(true);
        when(core.getPlugin()).thenReturn(plugin);
        when(core.getStorage()).thenReturn(storage);
        when(core.getConfig()).thenReturn(config);
        ProxyServer proxy = mock(ProxyServer.class);
        when(plugin.getProxy()).thenReturn(proxy);
        when(proxy.getPluginManager()).thenReturn(mock(PluginManager.class));
        when(core.getMessage("add-premium")).thenReturn("Premium enabled");
        when(core.getMessage("kick-antibot")).thenReturn("Please retry");
        config.set("premiumUuid", true);
        config.set("secondAttemptCracked", true);
    }

    @SuppressWarnings("unchecked")
    private static MistralFastLoginCore<ProxiedPlayer, CommandSender, MistralFastLoginBungee> mockCore() {
        return mock(MistralFastLoginCore.class);
    }

    @Test
    void upgradePinsConnectedOfflineIdAndStillRequiresOnlineAuthentication() {
        MistralStoredProfile profile = createOfflineProfile();
        ProxiedPlayer player = mock(ProxiedPlayer.class);
        PendingConnection previousConnection = mock(PendingConnection.class);
        when(player.getName()).thenReturn(ORIGINAL_NAME);
        when(player.getUniqueId()).thenReturn(ORIGINAL_UUID);
        when(player.getPendingConnection()).thenReturn(previousConnection);
        when(player.isConnected()).thenReturn(true);

        new MistralAsyncToggleMessage(core, player, ORIGINAL_NAME, true, true).run();

        verify(storage).save(profile);
        assertEquals(ORIGINAL_UUID, profile.getPreservedOfflineUuid());
        assertTrue(profile.isOnlinemodePreferred());
        assertNull(profile.getId());

        PendingConnection joining = mock(PendingConnection.class);
        InetSocketAddress address = new InetSocketAddress("127.0.0.1", 25565);
        when(joining.getName()).thenReturn(ORIGINAL_NAME);
        when(joining.getAddress()).thenReturn(address);
        PreLoginEvent preLogin = mock(PreLoginEvent.class);
        when(preLogin.getConnection()).thenReturn(joining);
        // The legacy retry option must not let a stored premium preference fall back to offline mode.
        when(core.hasFailedLogin("127.0.0.1", ORIGINAL_NAME)).thenReturn(true);
        new MistralAsyncPremiumCheck(plugin, preLogin, joining, ORIGINAL_NAME).run();
        verify(joining).setOnlineMode(true);
        verify(core, never()).hasFailedLogin("127.0.0.1", ORIGINAL_NAME);
        verify(preLogin).completeIntent(plugin);
    }

    @Test
    void verifiedLoginForwardsStoredOfflineIdAndKeepsVerifiedUuid() throws Exception {
        UUID mojangUuid = UUID.randomUUID();
        MistralStoredProfile profile = createOfflineProfile();
        profile.setPreservedOfflineUuid(ORIGINAL_UUID);
        profile.setOnlinemodePreferred(true);
        InitialHandler handler = onlineHandler("RenamedPlayer", mojangUuid);
        MistralBungeeLoginSession session = new MistralBungeeLoginSession(handler.getName(), true, profile);

        runLogin(handler, session);

        assertEquals(ORIGINAL_UUID, handler.getRewriteId());
        assertEquals(ORIGINAL_UUID, handler.getUniqueId());
        assertEquals(mojangUuid, session.getUuid());
        assertEquals(mojangUuid, profile.getId());
        assertTrue(handler.isOnlineMode());
    }

    @Test
    void regularPremiumLoginKeepsMojangId() throws Exception {
        UUID mojangUuid = UUID.randomUUID();
        InitialHandler handler = onlineHandler("NewPlayer", mojangUuid);
        MistralStoredProfile profile = new MistralStoredProfile(null, handler.getName(), true,
                MistralFloodgateState.FALSE, "127.0.0.1");

        runLogin(handler, new MistralBungeeLoginSession(handler.getName(), true, profile));

        assertEquals(mojangUuid, handler.getUniqueId());
        assertEquals(mojangUuid, handler.getRewriteId());
    }

    @Test
    void offlineJoinCannotSkipProfileCheckAtAntiBotLimit() {
        PendingConnection connection = mock(PendingConnection.class);
        PreLoginEvent event = mock(PreLoginEvent.class);
        InetSocketAddress address = new InetSocketAddress("127.0.0.1", 25565);
        when(event.getConnection()).thenReturn(connection);
        when(connection.getAddress()).thenReturn(address);
        when(connection.getName()).thenReturn(ORIGINAL_NAME);
        when(antiBot.onIncomingConnection(address, ORIGINAL_NAME)).thenReturn(MistralAction.Ignore);

        new MistralConnectListener(plugin, antiBot).onPreLogin(event);

        verify(event).setCancelled(true);
        verify(event, never()).registerIntent(plugin);
    }

    @Test
    void offlineJoinDoesNotProceedWhenProfileCannotBeRead() {
        PendingConnection connection = mock(PendingConnection.class);
        PreLoginEvent event = mock(PreLoginEvent.class);
        when(storage.loadProfile(ORIGINAL_NAME)).thenReturn(null);

        new MistralAsyncPremiumCheck(plugin, event, connection, ORIGINAL_NAME).run();

        verify(event).setCancelled(true);
        verify(event).completeIntent(plugin);
    }

    private void runLogin(InitialHandler handler, MistralBungeeLoginSession session) {
        plugin.getSession().put(handler, session);
        LoginEvent event = new LoginEvent(handler, (result, error) -> { });
        new MistralConnectListener(plugin, antiBot).onLogin(event);
        assertFalse(event.isCancelled());
    }

    private MistralStoredProfile createOfflineProfile() {
        MistralStoredProfile profile = new MistralStoredProfile(1, null, ORIGINAL_NAME, false,
                MistralFloodgateState.FALSE, "127.0.0.1", Instant.now());
        when(storage.loadProfile(ORIGINAL_NAME)).thenReturn(profile);
        return profile;
    }

    private static InitialHandler onlineHandler(String name, UUID mojangUuid) throws Exception {
        BungeeCord proxy = mock(BungeeCord.class);
        Configuration proxyConfig = mock(Configuration.class);
        when(proxyConfig.isOnlineMode()).thenReturn(true);
        Field configField = BungeeCord.class.getField("config");
        configField.setAccessible(true);
        configField.set(proxy, proxyConfig);
        InitialHandler handler;
        try (MockedStatic<BungeeCord> bungee = mockStatic(BungeeCord.class)) {
            bungee.when(BungeeCord::getInstance).thenReturn(proxy);
            handler = new InitialHandler(proxy, null);
        }
        setField(handler, "name", name);
        setField(handler, "uniqueId", mojangUuid);
        setField(handler, "rewriteId", mojangUuid);
        return handler;
    }

    private static void setField(InitialHandler handler, String name, Object value) throws Exception {
        Field field = InitialHandler.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(handler, value);
    }
}

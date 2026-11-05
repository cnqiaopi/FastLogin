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
package mistral.fastlogin.bukkit.listener;

import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import mistral.fastlogin.bukkit.MistralBukkitLoginSession;
import mistral.fastlogin.bukkit.MistralBungeeManager;
import mistral.fastlogin.bukkit.MistralFastLoginBukkit;
import mistral.fastlogin.bukkit.task.MistralForceLoginTask;
import mistral.fastlogin.core.hooks.MistralAuthPlugin;
import mistral.fastlogin.core.message.MistralLoginActionMessage;
import mistral.fastlogin.core.message.MistralLoginActionMessage.MistralType;
import mistral.fastlogin.core.shared.MistralFastLoginCore;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.slf4j.Logger;

import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class MistralBungeeListenerTest {

    @Test
    void registeredBackendAccountIsNotAutomaticallyClaimed() throws Exception {
        try (MistralFixture fixture = new MistralFixture()) {
            when(fixture.authPlugin.isRegistered(MistralFixture.PLAYER_NAME)).thenReturn(true);

            fixture.receiveRegistration();
            fixture.finishRegistrationCheck();

            assertNull(fixture.session.get());
            assertTrue(fixture.backgroundTasks.isEmpty());
        }
    }

    @Test
    void knownPremiumAccountStillUsesLoginMessage() {
        try (MistralFixture fixture = new MistralFixture()) {
            fixture.finishJoin();

            fixture.receiveMessage(MistralType.LOGIN);

            assertNotNull(fixture.session.get());
            assertFalse(fixture.session.get().needsRegistration());
            assertTrue(fixture.session.get().isVerifiedPremium());
            fixture.assertLoginScheduled();
        }
    }

    @Test
    void unregisteredBackendAccountStillRequiresRegistration() {
        try (MistralFixture fixture = new MistralFixture()) {
            fixture.receiveRegistration();
            fixture.finishRegistrationCheck();

            assertNotNull(fixture.session.get());
            assertTrue(fixture.session.get().needsRegistration());
        }
    }

    @Test
    void registrationMessageBeforeJoinStartsLoginAfterJoin() {
        try (MistralFixture fixture = new MistralFixture()) {
            fixture.receiveRegistration();
            fixture.finishRegistrationCheck();
            assertTrue(fixture.backgroundTasks.isEmpty());

            fixture.finishJoin();

            fixture.assertLoginScheduled();
        }
    }

    @Test
    void registrationMessageAfterJoinStartsLogin() {
        try (MistralFixture fixture = new MistralFixture()) {
            fixture.finishJoin();
            fixture.receiveRegistration();
            fixture.finishRegistrationCheck();

            fixture.assertLoginScheduled();
        }
    }

    @Test
    void registrationCompletingDuringJoinDoesNotLoseLogin() {
        try (MistralFixture fixture = new MistralFixture()) {
            fixture.receiveRegistration();
            when(fixture.plugin.getSession(fixture.address)).thenAnswer(invocation -> {
                // The database result arrives after the join handler starts reading the session.
                fixture.backgroundTasks.remove(0).run();
                return null;
            });

            fixture.finishJoin();
            fixture.runMainTasks();

            fixture.assertLoginScheduled();
        }
    }

    @Test
    void disconnectedPlayerDoesNotReceiveDelayedRegistrationResult() {
        try (MistralFixture fixture = new MistralFixture()) {
            fixture.receiveRegistration();
            when(fixture.player.isOnline()).thenReturn(false);
            fixture.backgroundTasks.remove(0).run();

            fixture.runMainTasks();

            assertNull(fixture.session.get());
            assertTrue(fixture.backgroundTasks.isEmpty());
        }
    }

    @Test
    void disconnectedPlayerDoesNotRecreateJoinReadiness() {
        try (MistralFixture fixture = new MistralFixture()) {
            when(fixture.player.isOnline()).thenReturn(false);

            fixture.finishJoin();

            assertFalse(fixture.joinReady);
            assertTrue(fixture.backgroundTasks.isEmpty());
        }
    }

    private static class MistralFixture implements AutoCloseable {

        private static final String PLAYER_NAME = "PremiumPlayer";

        private final MistralFastLoginBukkit plugin = mock(MistralFastLoginBukkit.class);
        private final Player player = mock(Player.class);
        private final MistralAuthPlugin<Player> authPlugin;
        private final BukkitScheduler scheduler = mock(BukkitScheduler.class);
        private final MistralBungeeManager bungeeManager = mock(MistralBungeeManager.class);
        private final InetSocketAddress address = new InetSocketAddress("127.0.0.1", 25565);
        private final UUID proxyId = UUID.randomUUID();
        private final AtomicReference<MistralBukkitLoginSession> session = new AtomicReference<>();
        private final List<Runnable> backgroundTasks = new ArrayList<>();
        private final List<Runnable> mainTasks = new ArrayList<>();
        private final List<Runnable> delayedTasks = new ArrayList<>();
        private final MockedStatic<Bukkit> bukkit;
        private boolean joinReady;

        @SuppressWarnings("unchecked")
        MistralFixture() {
            authPlugin = mock(MistralAuthPlugin.class);
            MistralFastLoginCore<Player, CommandSender, MistralFastLoginBukkit> core =
                    mock(MistralFastLoginCore.class);
            when(plugin.getCore()).thenReturn(core);
            when(core.getAuthPluginHook()).thenReturn(authPlugin);
            when(plugin.getName()).thenReturn("FastLogin");
            when(plugin.getLog()).thenReturn(mock(Logger.class));
            when(plugin.getBungeeManager()).thenReturn(bungeeManager);
            when(bungeeManager.isProxyAllowed(proxyId)).thenReturn(true);
            when(bungeeManager.didJoinEventFired(player)).thenAnswer(invocation -> joinReady);
            doAnswer(invocation -> {
                joinReady = true;
                return null;
            }).when(bungeeManager).markJoinEventFired(player);
            when(player.getName()).thenReturn(PLAYER_NAME);
            when(player.isOnline()).thenReturn(true);
            Player.Spigot spigot = mock(Player.Spigot.class);
            when(player.spigot()).thenReturn(spigot);
            when(spigot.getRawAddress()).thenReturn(address);
            when(plugin.getSession(address)).thenAnswer(invocation -> session.get());
            doAnswer(invocation -> {
                session.set(invocation.getArgument(1));
                return null;
            }).when(plugin).putSession(eq(address), any(MistralBukkitLoginSession.class));

            bukkit = mockStatic(Bukkit.class);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            when(scheduler.runTaskAsynchronously(eq(plugin), any(Runnable.class))).thenAnswer(invocation -> {
                backgroundTasks.add(invocation.getArgument(1));
                return null;
            });
            when(scheduler.runTask(eq(plugin), any(Runnable.class))).thenAnswer(invocation -> {
                mainTasks.add(invocation.getArgument(1));
                return null;
            });
            when(scheduler.runTaskLater(eq(plugin), any(Runnable.class), anyLong())).thenAnswer(invocation -> {
                delayedTasks.add(invocation.getArgument(1));
                return null;
            });
        }

        private void receiveRegistration() {
            receiveMessage(MistralType.REGISTER);
        }

        private void receiveMessage(MistralType type) {
            MistralLoginActionMessage message = new MistralLoginActionMessage(type,
                    PLAYER_NAME, proxyId);
            ByteArrayDataOutput output = ByteStreams.newDataOutput();
            message.writeTo(output);
            new MistralBungeeListener(plugin).onPluginMessageReceived("fastlogin:force", player, output.toByteArray());
        }

        private void finishRegistrationCheck() {
            assertEquals(1, backgroundTasks.size());
            backgroundTasks.remove(0).run();
            runMainTasks();
        }

        private void runMainTasks() {
            while (!mainTasks.isEmpty()) {
                mainTasks.remove(0).run();
            }
        }

        private void finishJoin() {
            PlayerJoinEvent event = mock(PlayerJoinEvent.class);
            when(event.getPlayer()).thenReturn(player);
            new MistralConnectionListener(plugin).onPlayerJoin(event);
            assertEquals(1, delayedTasks.size());
            delayedTasks.remove(0).run();
        }

        private void assertLoginScheduled() {
            assertEquals(1, backgroundTasks.size());
            assertTrue(backgroundTasks.get(0) instanceof MistralForceLoginTask);
            assertTrue(joinReady);
        }

        @Override
        public void close() {
            bukkit.close();
        }
    }
}

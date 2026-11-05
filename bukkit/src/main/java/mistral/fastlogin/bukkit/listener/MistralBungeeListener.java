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

import mistral.fastlogin.bukkit.MistralBukkitLoginSession;
import mistral.fastlogin.bukkit.MistralFastLoginBukkit;
import mistral.fastlogin.bukkit.task.MistralForceLoginTask;
import mistral.fastlogin.core.MistralPremiumStatus;
import mistral.fastlogin.core.hooks.MistralAuthPlugin;
import mistral.fastlogin.core.message.MistralLoginActionMessage;
import mistral.fastlogin.core.message.MistralLoginActionMessage.MistralType;
import com.google.common.io.ByteArrayDataInput;
import com.google.common.io.ByteStreams;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/**
 * Responsible for receiving messages from a BungeeCord instance.
 * <p>
 * This class also receives the plugin message from the bungeecord version of this plugin in order to get notified if
 * the connection is in online mode.
 */
public class MistralBungeeListener implements PluginMessageListener {

    private final MistralFastLoginBukkit plugin;

    public MistralBungeeListener(MistralFastLoginBukkit plugin) {
        this.plugin = plugin;
    }

    @Override
    public void onPluginMessageReceived(@NotNull String channel, Player player, byte[] message) {
        ByteArrayDataInput dataInput = ByteStreams.newDataInput(message);

        MistralLoginActionMessage loginMessage = new MistralLoginActionMessage();
        loginMessage.readFrom(dataInput);

        plugin.getLog().debug("Received plugin message {}", loginMessage);

        Player targetPlayer = player;
        if (!loginMessage.getPlayerName().equals(player.getName())) {
            targetPlayer = Bukkit.getPlayerExact(loginMessage.getPlayerName());
        }

        if (targetPlayer == null) {
            plugin.getLog().warn("Force action player {} not found", loginMessage.getPlayerName());
            return;
        }

        // fail if target player is blocked because already authenticated or wrong bungeecord id
        if (targetPlayer.hasMetadata(plugin.getName())) {
            plugin.getLog().warn("Received message {} from a blocked player {}", loginMessage, targetPlayer);
        } else {
            UUID sourceId = loginMessage.getProxyId();
            if (plugin.getBungeeManager().isProxyAllowed(sourceId)) {
                readMessage(targetPlayer, loginMessage);
            } else {
                plugin.getLog().warn("Received proxy id: {} that doesn't exist in the proxy file", sourceId);
            }
        }
    }

    private void readMessage(Player player, MistralLoginActionMessage message) {
        String playerName = message.getPlayerName();
        MistralType type = message.getType();

        plugin.getLog().info("Player info {} command for {} from proxy", type, playerName);
        if (type == MistralType.LOGIN) {
            onLoginMessage(player, playerName);
        } else if (type == MistralType.REGISTER) {
            onRegisterMessage(player, playerName);
        } else if (type == MistralType.CRACKED) {
            //we don't start a force login task here so update it manually
            plugin.getPremiumPlayers().put(player.getUniqueId(), MistralPremiumStatus.CRACKED);
        }
    }

    private void onLoginMessage(Player player, String playerName) {
        MistralBukkitLoginSession playerSession = new MistralBukkitLoginSession(playerName, true);
        startLoginTaskIfReady(player, playerSession);
    }

    private void onRegisterMessage(Player player, String playerName) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            MistralAuthPlugin<Player> authPlugin = plugin.getCore().getAuthPluginHook();
            try {
                // An existing backend account must opt into premium login after authenticating normally.
                if (authPlugin != null && authPlugin.isRegistered(playerName)) {
                    plugin.getLog().info("Player {} already has a backend auth account. Skipping automatic "
                            + "registration; log in normally and use /premium to enable automatic login.", playerName);
                    return;
                }

                MistralBukkitLoginSession playerSession = new MistralBukkitLoginSession(playerName, false);

                // Serialize session delivery with the delayed join handler to avoid a lost login task.
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline() && !player.hasMetadata(plugin.getName())) {
                        startLoginTaskIfReady(player, playerSession);
                    }
                });
            } catch (Exception ex) {
                plugin.getLog().error("Failed to query isRegistered for player: {}", player, ex);
            }
        });
    }

    private void startLoginTaskIfReady(Player player, MistralBukkitLoginSession session) {
        session.setVerifiedPremium(true);
        plugin.putSession(player.spigot().getRawAddress(), session);

        // only start a new login task if the join event fired earlier. This event then didn't
        boolean result = plugin.getBungeeManager().didJoinEventFired(player);
        plugin.getLog().info("Delaying force login until join event fired?: {}", result);
        if (result) {
            Runnable forceLoginTask = new MistralForceLoginTask(plugin.getCore(), player, session);
            Bukkit.getScheduler().runTaskAsynchronously(plugin, forceLoginTask);
        }
    }
}

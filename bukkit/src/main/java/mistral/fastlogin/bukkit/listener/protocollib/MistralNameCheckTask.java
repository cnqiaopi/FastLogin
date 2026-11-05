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
package mistral.fastlogin.bukkit.listener.protocollib;

import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.events.PacketEvent;
import mistral.fastlogin.bukkit.MistralBukkitLoginSession;
import mistral.fastlogin.bukkit.MistralFastLoginBukkit;
import mistral.fastlogin.bukkit.event.MistralBukkitFastLoginPreLoginEvent;
import mistral.fastlogin.bukkit.listener.protocollib.packet.MistralClientPublicKey;
import mistral.fastlogin.core.shared.MistralJoinManagement;
import mistral.fastlogin.core.shared.event.MistralFastLoginPreLoginEvent;
import mistral.fastlogin.core.storage.MistralStoredProfile;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.security.PublicKey;
import java.util.Random;

public class MistralNameCheckTask extends MistralJoinManagement<Player, CommandSender, MistralProtocolLibLoginSource>
    implements Runnable {

    private final MistralFastLoginBukkit plugin;
    private final PacketEvent packetEvent;

    private final MistralClientPublicKey clientKey;
    private final PublicKey serverKey;

    private final Random random;

    private final Player player;
    private final String username;

    public MistralNameCheckTask(MistralFastLoginBukkit plugin, Random random, Player player, PacketEvent packetEvent,
                         String username, MistralClientPublicKey clientKey, PublicKey serverKey) {
        super(plugin.getCore(), plugin.getCore().getAuthPluginHook(), plugin.getBedrockService());

        this.plugin = plugin;
        this.packetEvent = packetEvent;
        this.clientKey = clientKey;
        this.serverKey = serverKey;
        this.random = random;
        this.player = player;
        this.username = username;
    }

    @Override
    public void run() {
        try {
            super.onLogin(username, new MistralProtocolLibLoginSource(player, random, serverKey, clientKey));
        } finally {
            ProtocolLibrary.getProtocolManager().getAsynchronousManager().signalPacketTransmission(packetEvent);
        }
    }

    @Override
    public MistralFastLoginPreLoginEvent callFastLoginPreLoginEvent(String username,
                                                                    MistralProtocolLibLoginSource source,
                                                                    MistralStoredProfile profile) {
        MistralBukkitFastLoginPreLoginEvent event = new MistralBukkitFastLoginPreLoginEvent(username, source, profile);
        plugin.getServer().getPluginManager().callEvent(event);
        return event;
    }

    //Minecraft server implementation
    //https://github.com/bergerkiller/CraftSource/blob/master/net.minecraft.server/LoginListener.java#L161
    @Override
    public void requestPremiumLogin(MistralProtocolLibLoginSource source, MistralStoredProfile profile,
                                    String username, boolean registered) {
        try {
            source.enableOnlinemode();
        } catch (Exception ex) {
            plugin.getLog().error("Cannot send encryption packet. Falling back to cracked login for: {}", profile, ex);
            return;
        }

        String ip = player.getAddress().getAddress().getHostAddress();
        core.addLoginAttempt(ip, username);

        byte[] verify = source.getVerifyToken();
        MistralClientPublicKey clientKey = source.getClientKey();

        MistralBukkitLoginSession playerSession = new MistralBukkitLoginSession(username, verify, clientKey,
                registered, profile);
        plugin.putSession(player.getAddress(), playerSession);
        //cancel only if the player has a paid account otherwise login as normal offline player
        synchronized (packetEvent.getAsyncMarker().getProcessingLock()) {
            packetEvent.setCancelled(true);
        }
    }

    @Override
    public void startCrackedSession(MistralProtocolLibLoginSource source, MistralStoredProfile profile,
                                    String username) {
        MistralBukkitLoginSession loginSession = new MistralBukkitLoginSession(username, profile);
        plugin.putSession(player.getAddress(), loginSession);
    }
}

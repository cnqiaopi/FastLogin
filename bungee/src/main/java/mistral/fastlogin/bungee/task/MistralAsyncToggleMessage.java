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
package mistral.fastlogin.bungee.task;

import com.github.games647.craftapi.UUIDAdapter;
import mistral.fastlogin.bungee.MistralFastLoginBungee;
import mistral.fastlogin.bungee.event.MistralBungeeFastLoginPremiumToggleEvent;
import mistral.fastlogin.core.shared.MistralFastLoginCore;
import mistral.fastlogin.core.shared.MistralFloodgateState;
import mistral.fastlogin.core.shared.event.MistralFastLoginPremiumToggleEvent.MistralPremiumToggleReason;
import mistral.fastlogin.core.storage.MistralStoredProfile;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.connection.ProxiedPlayer;

import java.util.UUID;

public class MistralAsyncToggleMessage implements Runnable {

    private final MistralFastLoginCore<ProxiedPlayer, CommandSender, MistralFastLoginBungee> core;
    private final ProxiedPlayer sender;
    private final String targetPlayer;
    private final boolean toPremium;
    private final boolean isPlayerSender;

    public MistralAsyncToggleMessage(MistralFastLoginCore<ProxiedPlayer, CommandSender, MistralFastLoginBungee> core,
             ProxiedPlayer sender, String playerName, boolean toPremium, boolean playerSender) {
        this.core = core;
        this.sender = sender;
        this.targetPlayer = playerName;
        this.toPremium = toPremium;
        this.isPlayerSender = playerSender;
    }

    @Override
    public void run() {
        if (toPremium) {
            activatePremium();
        } else {
            turnOffPremium();
        }
    }

    private void turnOffPremium() {
        MistralStoredProfile playerProfile = core.getStorage().loadProfile(targetPlayer);
        //existing player is already cracked
        if (playerProfile.isExistingPlayer() && !playerProfile.isOnlinemodePreferred()) {
            sendMessage("not-premium");
            return;
        }

        playerProfile.setOnlinemodePreferred(false);
        playerProfile.setId(null);
        core.getStorage().save(playerProfile);
        MistralPremiumToggleReason reason = (!isPlayerSender
                || !sender.getName().equalsIgnoreCase(playerProfile.getName()))
            ? MistralPremiumToggleReason.COMMAND_OTHER : MistralPremiumToggleReason.COMMAND_SELF;
        core.getPlugin().getProxy().getPluginManager().callEvent(
                new MistralBungeeFastLoginPremiumToggleEvent(playerProfile, reason));

        if (isPlayerSender && core.getConfig().getBoolean("kick-toggle", true)) {
            sender.disconnect(TextComponent.fromLegacyText(core.getMessage("remove-premium")));
        } else {
            sendMessage("remove-premium");
        }
    }

    private void activatePremium() {
        MistralStoredProfile playerProfile = core.getStorage().loadProfile(targetPlayer);
        if (playerProfile == null) {
            return;
        }
        if (playerProfile.isOnlinemodePreferred()) {
            sendMessage("already-exists");
            return;
        }

        preserveOfflineUuid(playerProfile);
        playerProfile.setOnlinemodePreferred(true);
        core.getStorage().save(playerProfile);
        MistralPremiumToggleReason reason = (!isPlayerSender
                || !sender.getName().equalsIgnoreCase(playerProfile.getName()))
            ? MistralPremiumToggleReason.COMMAND_OTHER : MistralPremiumToggleReason.COMMAND_SELF;
        core.getPlugin().getProxy().getPluginManager().callEvent(
                new MistralBungeeFastLoginPremiumToggleEvent(playerProfile, reason));
        sendMessage("add-premium");
    }

    private void preserveOfflineUuid(MistralStoredProfile profile) {
        if (!core.getPlugin().isPreservingOfflineUuids() || profile.getPreservedOfflineUuid() != null
                || profile.getFloodgate() == MistralFloodgateState.TRUE) {
            return;
        }

        // The backend has already authorized the /premium command. Capture the UUID of the target, not its carrier.
        ProxiedPlayer target = isPlayerSender && sender.getName().equalsIgnoreCase(targetPlayer)
                ? sender : core.getPlugin().getProxy().getPlayer(targetPlayer);
        if (target != null && target.isConnected() && !target.getPendingConnection().isOnlineMode()) {
            UUID offlineUuid = target.getUniqueId();
            if (UUIDAdapter.generateOfflineId(target.getName()).equals(offlineUuid)) {
                profile.setPreservedOfflineUuid(offlineUuid);
            }
        }
    }

    private void sendMessage(String localeId) {
        String message = core.getMessage(localeId);
        if (isPlayerSender) {
            sender.sendMessage(TextComponent.fromLegacyText(message));
        } else {
            CommandSender console = ProxyServer.getInstance().getConsole();
            console.sendMessage(TextComponent.fromLegacyText(message));
        }
    }
}

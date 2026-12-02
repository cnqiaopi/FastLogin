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

import mistral.fastlogin.bungee.MistralBungeeLoginSession;
import mistral.fastlogin.bungee.MistralBungeeLoginSource;
import mistral.fastlogin.bungee.MistralFastLoginBungee;
import mistral.fastlogin.bungee.event.MistralBungeeFastLoginPreLoginEvent;
import mistral.fastlogin.core.shared.MistralJoinManagement;
import mistral.fastlogin.core.shared.event.MistralFastLoginPreLoginEvent;
import mistral.fastlogin.core.storage.MistralStoredProfile;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.connection.PendingConnection;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.event.PreLoginEvent;

public class MistralAsyncPremiumCheck
        extends MistralJoinManagement<ProxiedPlayer, CommandSender, MistralBungeeLoginSource>
        implements Runnable {

    private final MistralFastLoginBungee plugin;
    private final PreLoginEvent preLoginEvent;

    private final String username;
    private final PendingConnection connection;

    public MistralAsyncPremiumCheck(MistralFastLoginBungee plugin, PreLoginEvent preLoginEvent,
                                    PendingConnection connection,
                             String username) {
        super(plugin.getCore(), plugin.getCore().getAuthPluginHook(), plugin.getBedrockService());

        this.plugin = plugin;
        this.preLoginEvent = preLoginEvent;
        this.connection = connection;
        this.username = username;
    }

    @Override
    public void run() {
        plugin.getSession().remove(connection);

        try {
            super.onLogin(username, new MistralBungeeLoginSource(connection, preLoginEvent));
        } finally {
            preLoginEvent.completeIntent(plugin);
        }
    }

    @Override
    public MistralFastLoginPreLoginEvent callFastLoginPreLoginEvent(String username, MistralBungeeLoginSource source,
                                                             MistralStoredProfile profile) {
        return plugin.getProxy().getPluginManager()
                .callEvent(new MistralBungeeFastLoginPreLoginEvent(username, source, profile));
    }

    @Override
    protected void onProfileUnavailable(MistralBungeeLoginSource source) {
        if (plugin.isPreservingOfflineUuids() && !source.getConnection().isOnlineMode()) {
            source.kick(core.getMessage("kick-profile-unavailable"));
        }
    }

    @Override
    public void requestPremiumLogin(MistralBungeeLoginSource source, MistralStoredProfile profile,
                                    String username, boolean registered) {
        source.enableOnlinemode();
        plugin.getSession().put(source.getConnection(), new MistralBungeeLoginSession(username, registered, profile));

        String ip = source.getAddress().getAddress().getHostAddress();
        plugin.getCore().addLoginAttempt(ip, username);
    }

    @Override
    public void startCrackedSession(MistralBungeeLoginSource source, MistralStoredProfile profile, String username) {
        plugin.getSession().put(source.getConnection(), new MistralBungeeLoginSession(username, false, profile));
    }
}

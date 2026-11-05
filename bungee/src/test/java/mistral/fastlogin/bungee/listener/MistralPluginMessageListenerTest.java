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

import mistral.fastlogin.bungee.MistralFastLoginBungee;
import net.md_5.bungee.api.connection.PendingConnection;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.event.PluginMessageEvent;
import org.junit.jupiter.api.Test;

import java.util.concurrent.ConcurrentHashMap;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MistralPluginMessageListenerTest {

    @Test
    void successMessageIsIgnoredWhenLoginSessionWasAlreadyRemoved() {
        MistralFastLoginBungee plugin = mock(MistralFastLoginBungee.class);
        ProxiedPlayer player = mock(ProxiedPlayer.class);
        PendingConnection connection = mock(PendingConnection.class);
        when(plugin.getName()).thenReturn("FastLogin");
        when(plugin.getSession()).thenReturn(new ConcurrentHashMap<>());
        when(player.getPendingConnection()).thenReturn(connection);
        when(connection.isOnlineMode()).thenReturn(true);

        new MistralPluginMessageListener(plugin).onSuccessMessage(player);

        verify(plugin, never()).getCore();
    }

    @Test
    void unrelatedChannelWithFastLoginPrefixIsNotCancelled() {
        MistralFastLoginBungee plugin = mock(MistralFastLoginBungee.class);
        PluginMessageEvent event = mock(PluginMessageEvent.class);
        when(plugin.getName()).thenReturn("FastLogin");
        when(event.getTag()).thenReturn("fastlogin-extra:message");
        when(event.isCancelled()).thenReturn(false);

        new MistralPluginMessageListener(plugin).onPluginMessage(event);

        verify(event, never()).setCancelled(true);
    }
}

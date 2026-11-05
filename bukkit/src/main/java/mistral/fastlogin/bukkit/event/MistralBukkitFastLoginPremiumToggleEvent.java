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
package mistral.fastlogin.bukkit.event;

import mistral.fastlogin.core.shared.event.MistralFastLoginPremiumToggleEvent;
import mistral.fastlogin.core.storage.MistralStoredProfile;
import org.bukkit.command.CommandSender;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

public class MistralBukkitFastLoginPremiumToggleEvent extends Event implements MistralFastLoginPremiumToggleEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final CommandSender invoker;
    private final MistralStoredProfile profile;
    private final MistralPremiumToggleReason reason;

    public MistralBukkitFastLoginPremiumToggleEvent(CommandSender invoker, MistralStoredProfile profile,
                                                    MistralPremiumToggleReason reason) {
        super(true);

        this.invoker = invoker;
        this.profile = profile;
        this.reason = reason;
    }

    @Override
    public MistralStoredProfile getProfile() {
        return profile;
    }

    /**
     * @return who triggered this change. This could be a Player for itself or others (Admin) or the console.
     */
    public CommandSender getInvoker() {
        return invoker;
    }

    @Override
    public MistralPremiumToggleReason getReason() {
        return reason;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}

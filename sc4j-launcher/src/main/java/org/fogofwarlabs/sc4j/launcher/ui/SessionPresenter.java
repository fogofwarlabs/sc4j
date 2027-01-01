package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.application.Platform;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.Account;
import org.fogofwarlabs.sc4j.launcher.app.LauncherController;
import org.fogofwarlabs.sc4j.launcher.app.LauncherServices;
import org.fogofwarlabs.sc4j.launcher.session.FriendCode;
import org.fogofwarlabs.sc4j.launcher.session.LauncherSessionView;
import org.fogofwarlabs.sc4j.launcher.translation.LauncherTranslation;
import org.fogofwarlabs.sc4j.launcher.ui.session.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.TimeUnit;

/**
 * Shows the session of the logged-in account in a {@link LauncherWindow}: the account menu, the Chat screen with the session's channels and
 * whispers, and the dot of the Chat entry while a line or a whisper is unread ({@link Conversations#hasUnread()}). Plays the chat sound for a
 * line or whisper outside the shown conversation unless muted ({@link ChatAlerts}), and translates the chat lines of other players while the
 * chosen translation preset is installed ({@link ChatTranslations}).
 */
final class SessionPresenter {
    private final @NotNull LauncherWindow window;
    private final @NotNull LauncherController controller;
    private final @NotNull LauncherServices services;

    private final @NotNull Account account;
    private final @NotNull LauncherSessionView session;

    private final @NotNull Conversations conversations;
    private final @NotNull ChatAlerts alerts;
    private final @NotNull ChatTranslations translations;

    private @NotNull AccountMenu accountMenu;
    private @Nullable ChatScreen chatScreen;

    /**
     * Creates a {@link SessionPresenter} instance for an opened session, with its account menu.
     *
     * @param window     the launcher window
     * @param controller the launcher's state and actions
     * @param account    the logged-in account
     * @param session    the account's opened session
     */
    SessionPresenter(@NotNull LauncherWindow window, @NotNull LauncherController controller, @NotNull Account account,
                     @NotNull LauncherSessionView session) {
        LauncherTranslation translation = controller.getServices().getTranslation();

        this.window     = window;
        this.controller = controller;
        this.services   = controller.getServices();

        this.account = account;
        this.session = session;

        this.conversations = new Conversations(session);
        this.alerts        = new ChatAlerts(session);
        this.translations  = new ChatTranslations(translation, translation::findActivePresetId, Platform::runLater);

        this.accountMenu = this.createAccountMenu();
        this.chatScreen  = null;

        this.conversations.setOnRead(window::updateChatDot);
        this.translations.setOnChanged(this::updateChatScreen);
    }

    /**
     * @return {@code true} if a line or a whisper is unread, {@code false} otherwise
     */
    boolean hasUnread() {
        return this.conversations.hasUnread();
    }

    /**
     * Shows the session's latest views in the account menu, on the Chat screen and in the dot of the Chat entry, and plays the chat sound
     * for lines and whispers outside the shown conversation ({@link ChatAlerts}).
     */
    void showChange() {
        ChatScreen shownChat = this.chatScreen;
        boolean looking = shownChat != null && this.window.getSection() == LauncherShell.Section.CHAT && this.window.getStage().isFocused();
        boolean muted = this.controller.getSettings().isChatSoundMuted();
        long nowMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime());

        if (this.alerts.decide(looking ? shownChat.findShownChannel() : null, looking ? shownChat.findShownPlayer() : null, muted, nowMillis)) {
            this.services.getPlayChatSound().run();
        }

        this.accountMenu.update();

        if (shownChat != null) {
            shownChat.update();
        }

        this.window.updateChatDot();
    }

    /**
     * Opens the account menu.
     */
    void openAccountMenu() {
        this.accountMenu.open();
    }

    /**
     * Builds the account menu again, in the window's current shell and texts.
     */
    void rebuildAccountMenu() {
        this.accountMenu = this.createAccountMenu();
    }

    /**
     * Creates the Chat screen of the session, which the window shows until {@link #hideChatScreen}.
     *
     * @return the created Chat screen
     */
    @NotNull ChatScreen createChatScreen() {
        ChatScreen.Actions actions = new ChatScreen.Actions() {
            /**
             * Called when the user copies text: a player's name or the selected text of the log.
             *
             * @param text the text for the clipboard
             */
            @Override
            public void onCopy(@NotNull String text) {
                SessionPresenter.this.window.copy(text);
            }

            /**
             * Called when the user opens a link of the log after confirming it.
             *
             * @param address the {@code http} or {@code https} address
             */
            @Override
            public void onOpenWebsite(@NotNull String address) {
                SessionPresenter.this.services.getShowDocument().accept(address);
            }
        };
        ChatScreen screen = new ChatScreen(this.window.getShell(), this.window.getTexts(), this.controller.getMods()::findName,
                                           this.account.getTaggedName(), this.session, this.conversations, this.translations, actions);

        this.chatScreen = screen;
        screen.update();

        return screen;
    }

    /**
     * Forgets the Chat screen after the window shows another view.
     */
    void hideChatScreen() {
        this.chatScreen = null;
    }

    /**
     * Stops following the chat's translations; called when the session closes.
     */
    void close() {
        this.chatScreen = null;
        this.translations.setOnChanged(null);
    }

    private @NotNull AccountMenu createAccountMenu() {
        AccountMenu.Actions actions = new AccountMenu.Actions() {
            /**
             * Called when the user logs out.
             */
            @Override
            public void onLogOut() {
                SessionPresenter.this.window.logOut();
            }

            /**
             * Called when the user copies the account's friend code.
             *
             * @param text the text for the clipboard
             */
            @Override
            public void onCopy(@NotNull String text) {
                SessionPresenter.this.window.copy(text);
            }

            /**
             * Called when the user whispers to a friend.
             *
             * @param player     the friend's friend code
             * @param taggedName the friend's name and tag
             */
            @Override
            public void onWhisper(@NotNull FriendCode player, @NotNull String taggedName) {
                SessionPresenter.this.showWhispers(player, taggedName);
            }
        };
        AccountMenu created = new AccountMenu(this.window.getShell(), this.window.getTexts(), this.controller.getMods()::findName,
                                              this.account.getTaggedName(), this.session, actions);

        created.update();

        return created;
    }

    /**
     * Updates the shown Chat screen after a translation arrives or a line switches its text.
     */
    private void updateChatScreen() {
        ChatScreen shownChat = this.chatScreen;

        if (shownChat != null) {
            shownChat.update();
        }
    }

    /**
     * Shows a player's whisper conversation on the Chat screen, which it shows first if another screen is shown.
     *
     * @param player     the player's friend code
     * @param taggedName the player's name and tag
     */
    private void showWhispers(@NotNull FriendCode player, @NotNull String taggedName) {
        if (this.window.getSection() != LauncherShell.Section.CHAT || this.chatScreen == null) {
            this.window.showSection(LauncherShell.Section.CHAT);
        }

        ChatScreen shown = this.chatScreen;

        if (shown != null) {
            shown.showWhispers(player, taggedName);
        }
    }
}

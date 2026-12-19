package sealmc.swe3tie.sealcore.modules.messages;

import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.module.SealModule;

/**
 * Chat formatting and private messaging ({@code /msg}, {@code /w}, {@code /r}) module.
 */
public final class MessagesModule extends SealModule {

    private final MessagesService service = new MessagesService(this);
    private final MessagesCommand command = new MessagesCommand(this);
    private final MessagesListener listener = new MessagesListener(this);
    private volatile MessagesConfig messagesConfig = MessagesConfig.load(null);

    public MessagesModule(@NotNull SealCore core) {
        super(core, "messages");
    }

    @Override
    protected void onRegisterCommands() {
        this.messagesConfig = MessagesConfig.load(this.config());
        this.command.register();
    }

    @Override
    protected void onEnable() {
        this.messagesConfig = MessagesConfig.load(this.config());
        this.listen(this.listener);
        this.listener.refreshOnlineCaches();
        this.track(this.core.scheduler().globalTimer(this.listener::refreshOnlineCaches, 300L, 300L));
    }

    @Override
    protected void onReload() {
        this.messagesConfig = MessagesConfig.load(this.config());
        this.listener.refreshOnlineCaches();
    }

    @Override
    protected void onDisable() {
        this.listener.clearCache();
        this.service.clearAll();
    }

    @NotNull
    public MessagesConfig messagesConfig() {
        return this.messagesConfig;
    }

    @NotNull
    public MessagesService service() {
        return this.service;
    }
}

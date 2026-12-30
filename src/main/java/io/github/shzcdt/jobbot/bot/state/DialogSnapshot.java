package io.github.shzcdt.jobbot.bot.state;

import java.util.UUID;

public record DialogSnapshot(UUID flowId, UUID revision, DialogState state, OrderDraft draft) {
}

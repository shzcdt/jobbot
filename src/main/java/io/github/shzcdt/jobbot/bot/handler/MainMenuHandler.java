package io.github.shzcdt.jobbot.bot.handler;

import io.github.shzcdt.jobbot.bot.InlineButton;
import io.github.shzcdt.jobbot.bot.OutgoingMessage;
import io.github.shzcdt.jobbot.bot.dto.BotUpdate;
import io.github.shzcdt.jobbot.bot.state.DialogState;
import io.github.shzcdt.jobbot.domain.UserEntity;
import io.github.shzcdt.jobbot.domain.UserRole;
import io.github.shzcdt.jobbot.service.UserService;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Главное меню: /start регистрирует пользователя и показывает роли/действия.
 */
@Component
public class MainMenuHandler implements InputHandler {

    private final UserService userService;

    public MainMenuHandler(UserService userService) {
        this.userService = userService;
    }

    @Override
    public DialogState state() {
        return DialogState.MAIN_MENU;
    }

    @Override
    public OutgoingMessage handle(BotUpdate update) {
        UserEntity user = userService.getOrCreate(update.telegramUserId(), update.username());
        boolean isStart = update.text() != null && update.text().trim().toLowerCase().startsWith("/start");
        String displayName = update.username() == null ? "студент" : "@" + update.username();
        String role = user.getCurrentRole() == null ? "не выбрана" : ruRole(user.getCurrentRole());

        String text = (isStart ? "👋 Привет, " + displayName + "!\n\n" : "")
                + "JobBot — маркетплейс студзаданий: лабы, подготовка к КТ, курсовые.\n"
                + "Текущая роль: " + role + ".\n\nВыбери действие:";

        return OutgoingMessage.withButtons(update.chatId(), text, List.of(
                List.of(new InlineButton("🛠 Я исполнитель", "role:switch:EXECUTOR")),
                List.of(new InlineButton("📋 Я заказчик", "role:switch:CUSTOMER")),
                List.of(new InlineButton("➕ Разместить задание", "order:new")),
                List.of(new InlineButton("📚 Мои заказы", "menu:myorders")),
                List.of(new InlineButton("🔍 Найти заказ", "menu:find"),
                        new InlineButton("🧰 Мои работы", "menu:myjobs")),
                List.of(new InlineButton("👤 Профиль", "menu:profile"))));
    }

    private String ruRole(UserRole role) {
        return switch (role) {
            case EXECUTOR -> "исполнитель 🛠";
            case CUSTOMER -> "заказчик 📋";
            case ADMIN -> "админ";
        };
    }
}

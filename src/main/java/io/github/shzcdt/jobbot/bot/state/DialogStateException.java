package io.github.shzcdt.jobbot.bot.state;

public class DialogStateException extends IllegalStateException {

    private DialogStateException(String message, Throwable cause) {
        super(message, cause);
    }

    public static DialogStateException changed() {
        return new DialogStateException("Диалог изменился или истёк. Открой актуальное меню через /start.", null);
    }

    static DialogStateException unavailable(Throwable cause) {
        return new DialogStateException("Диалоги временно недоступны. Попробуй ещё раз позже.", cause);
    }
}

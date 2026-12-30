package ru.superpigs;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public final class PigNames {
    private static final List<String> SHORT = List.of(
            "Боря", "Пух", "Боб", "Рик", "Бублик", "Плюш", "Пончик", "Кекс", "Гоша", "Фунтик",
            "Пиксель", "Трюфель", "Жорик", "Чип", "Байт", "Персик", "Мартин", "Кузя", "Сёма", "Тимоха",
            "Филя", "Яша", "Зефир", "Коржик", "Пряник", "Шкварыч", "Лёлик", "Болик", "Арчи", "Оскар",
            "Фома", "Прохор", "Василий", "Степан", "Макар", "Тихон", "Добрыня", "Емеля");
    private static final List<String> FORMAL = List.of(
            "Бенедикт", "Константин", "Августин", "Аристарх", "Феофан", "Иннокентий", "Арсений",
            "Леопольд", "Мефодий", "Савелий", "Эдуард", "Модест", "Платон", "Корнелий", "Евграф");
    private static final List<String> TITLES = List.of(
            "Профессор", "Сэр", "Генерал", "Барон", "Капитан", "Лорд", "Доктор", "Маркиз", "Дядя", "Магистр");
    private static final List<String> EPITHETS = List.of(
            "Морковкин", "Хрюкштейн", "Пятачковский", "Желудев", "из Дубравы", "Грязелюб",
            "Свекольный", "Картофельный", "Великолепный", "Невозмутимый", "Третий", "Кабачковый");

    private PigNames() {}

    public static String randomName() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return switch (random.nextInt(5)) {
            case 0, 1 -> pick(SHORT);
            case 2 -> pick(FORMAL);
            case 3 -> pick(TITLES) + " " + pick(SHORT);
            default -> pick(FORMAL) + " " + pick(EPITHETS);
        };
    }

    private static String pick(List<String> list) {
        return list.get(ThreadLocalRandom.current().nextInt(list.size()));
    }
}

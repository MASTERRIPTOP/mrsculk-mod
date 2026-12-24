package mrsculk.paper;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;

/** The four journals of the scientists who made him. */
final class Books {
    private static final String[][] TEXT = {
        {"Журнал I: Сифт",
            "Запись 1.\n\nРазлом, который пиглины зовут Сифтом, снова открылся. Мы подняли из него первую пробу.\n\nОна тёплая. И она слушает.",
            "Запись 4.\n\nВещество растёт на всём, что когда-то жило. Оно не ест плоть, оно запоминает её.\n\nНазвали скалком."},
        {"Журнал II: Пленник",
            "Запись 11.\n\nДля опытов нужен живой образец. Стража привела шпиона с поверхности. Имени он не назвал.\n\nТеперь оно ему и не понадобится.",
            "Запись 13.\n\nСовет разрешил главное: сердце заменим Ядром Стража. Стол готов."},
        {"Журнал III: Вживление",
            "Запись 17.\n\nЯдро прижилось за минуту. Сердце мы вынули, а он продолжал дышать.\n\nПотом перестал дышать. И продолжал смотреть.",
            "Запись 18.\n\nОторванная рука отросла к утру. Вторая рана того же рода уже почти не вредит ему.\n\nОн учится."},
        {"Журнал IV: Тишина",
            "Запись 23.\n\nРазум разрушен. Опыт признан провальным, лабораторию закрываем. Образец оставим в темноте.",
            "Запись последняя.\n\nСвет погас. Я слышу стук. Если кто-то это читает: бей только в грудь, когда Ядро открыто. Всё остальное он переживёт."},
    };

    static List<ItemStack> all() {
        List<ItemStack> l = new ArrayList<>();
        for (String[] t : TEXT) {
            ItemStack s = new ItemStack(Material.WRITTEN_BOOK);
            s.editMeta(BookMeta.class, m -> {
                m.title(Component.text(t[0]));
                m.author(Component.text("Учёный Древнего Города"));
                for (int i = 1; i < t.length; i++) m.addPages(Component.text(t[i]));
            });
            l.add(s);
        }
        return l;
    }

    static ItemStack any() {
        return all().get(ThreadLocalRandom.current().nextInt(TEXT.length));
    }

    private Books() {}
}

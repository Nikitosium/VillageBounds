package hik1tka.vb.item;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.List;

/**
 * Спільне сховище Settlement Project для папки документів і портфеля.
 * Проєкти лежать у NBT самого предмета-контейнера, тому не важливо, як вони туди потрапили
 * (крафт, GUI), формат один.
 */
public final class ProjectStorage {
    public static final String TAG_DOCUMENTS = "SavedDocuments";

    /** Скільки проєктів вміщає папка документів. */
    public static final int FOLDER_CAPACITY = 20;
    /** Скільки проєктів вміщає портфель (кратно 9, це ряди в GUI). */
    public static final int PORTFOLIO_CAPACITY = 27;

    private ProjectStorage() {
    }

    public static boolean isContainer(ItemStack stack) {
        return stack.getItem() instanceof DocumentFolderItem || stack.getItem() instanceof PortfolioItem;
    }

    public static boolean isProject(ItemStack stack) {
        return stack.getItem() instanceof SettlementProjectItem;
    }

    public static int capacity(ItemStack container) {
        if (container.getItem() instanceof PortfolioItem) {
            return PORTFOLIO_CAPACITY;
        }
        if (container.getItem() instanceof DocumentFolderItem) {
            return FOLDER_CAPACITY;
        }
        return 0;
    }

    public static List<ItemStack> read(ItemStack container) {
        List<ItemStack> result = new ArrayList<>();
        NbtCompound nbt = container.getNbt();

        if (nbt == null || !nbt.contains(TAG_DOCUMENTS, NbtElement.LIST_TYPE)) {
            return result;
        }

        NbtList list = nbt.getList(TAG_DOCUMENTS, NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < list.size(); i++) {
            ItemStack stack = ItemStack.fromNbt(list.getCompound(i));
            if (!stack.isEmpty()) {
                result.add(stack);
            }
        }

        return result;
    }

    public static void write(ItemStack container, List<ItemStack> projects) {
        NbtList list = new NbtList();
        for (ItemStack project : projects) {
            if (project.isEmpty()) {
                continue;
            }
            NbtCompound itemNbt = new NbtCompound();
            project.writeNbt(itemNbt);
            list.add(itemNbt);
        }

        if (list.isEmpty()) {
            NbtCompound nbt = container.getNbt();
            if (nbt != null) {
                nbt.remove(TAG_DOCUMENTS);
                if (nbt.isEmpty()) {
                    container.setNbt(null);
                }
            }
            return;
        }

        container.getOrCreateNbt().put(TAG_DOCUMENTS, list);
    }

    public static void appendTooltip(ItemStack container, List<Text> tooltip) {
        List<ItemStack> projects = read(container);

        tooltip.add(Text.translatable("tooltip.villagebounds.documents", projects.size(), capacity(container))
                .formatted(Formatting.GRAY));

        int shown = 0;
        for (ItemStack project : projects) {
            if (shown >= 6) {
                break;
            }

            NbtCompound nbt = project.getNbt();
            if (nbt == null) {
                continue;
            }

            String name = nbt.getString("RegisteredVillageName");
            if (name.isEmpty()) {
                name = nbt.getString("VillageName");
            }

            if (!name.isEmpty()) {
                tooltip.add(Text.literal(" - " + name).formatted(Formatting.DARK_GRAY));
                shown++;
            }
        }
    }
}

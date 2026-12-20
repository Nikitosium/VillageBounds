package hik1tka.vb.screen;

import hik1tka.vb.item.ProjectStorage;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;

import java.util.ArrayList;
import java.util.List;

public class PortfolioScreenHandler extends ScreenHandler {
    public static final int SLOTS_PER_ROW = 9;

    private final ItemStack portfolio;
    private final PlayerInventory playerInventory;
    private final SimpleInventory inventory;
    private final int rows;

    // Конструктор для клієнта
    public PortfolioScreenHandler(int syncId, PlayerInventory playerInventory) {
        this(syncId, playerInventory, ItemStack.EMPTY);
    }

    // Конструктор для сервера: portfolio це справжній стак з інвентаря гравця
    public PortfolioScreenHandler(int syncId, PlayerInventory playerInventory, ItemStack portfolio) {
        super(ModScreenHandlers.PORTFOLIO_SCREEN_HANDLER, syncId);
        this.portfolio = portfolio;
        this.playerInventory = playerInventory;

        int capacity = ProjectStorage.PORTFOLIO_CAPACITY;
        this.rows = (capacity + SLOTS_PER_ROW - 1) / SLOTS_PER_ROW;
        this.inventory = new SimpleInventory(capacity);

        if (!portfolio.isEmpty()) {
            List<ItemStack> stored = ProjectStorage.read(portfolio);
            for (int i = 0; i < stored.size() && i < capacity; i++) {
                inventory.setStack(i, stored.get(i));
            }
        }

        // Слухач ставимо після завантаження: кожна зміна одразу пишеться в NBT портфеля
        inventory.addListener(sender -> save());

        // Слоти портфеля
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < SLOTS_PER_ROW; col++) {
                int index = col + row * SLOTS_PER_ROW;
                if (index >= capacity) {
                    break;
                }
                this.addSlot(new ProjectSlot(inventory, index, 8 + col * 18, 18 + row * 18));
            }
        }

        // Інвентар гравця (як у ванільного скрині)
        int offset = (rows - 4) * 18;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInventory, col + row * 9 + 9, 8 + col * 18, 103 + row * 18 + offset));
            }
        }
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInventory, col, 8 + col * 18, 161 + offset));
        }
    }

    public int getRows() {
        return rows;
    }

    public int getCapacity() {
        return inventory.size();
    }

    /** Проєкти, що зараз лежать у відкритому портфелі (працює і на клієнті: слоти синхронізуються). */
    public List<ItemStack> getStoredProjects() {
        List<ItemStack> result = new ArrayList<>();
        for (int i = 0; i < inventory.size(); i++) {
            ItemStack stack = inventory.getStack(i);
            if (ProjectStorage.isProject(stack)) {
                result.add(stack);
            }
        }
        return result;
    }

    private void save() {
        if (portfolio.isEmpty()) {
            return;
        }

        List<ItemStack> projects = new ArrayList<>();
        for (int i = 0; i < inventory.size(); i++) {
            ItemStack stack = inventory.getStack(i);
            if (!stack.isEmpty()) {
                projects.add(stack);
            }
        }

        ProjectStorage.write(portfolio, projects);
    }

    @Override
    public void onSlotClick(int slotIndex, int button, SlotActionType actionType, PlayerEntity player) {
        if (!portfolio.isEmpty()) {
            // Сам портфель не можна ні взяти, ні викинути, ні поміняти місцями поки він відкритий
            if (slotIndex >= 0 && slotIndex < this.slots.size() && this.slots.get(slotIndex).getStack() == portfolio) {
                return;
            }

            if (actionType == SlotActionType.SWAP && button >= 0 && button <= 40
                    && playerInventory.getStack(button) == portfolio) {
                return;
            }
        }

        super.onSlotClick(slotIndex, button, actionType, player);
    }

    @Override
    public ItemStack quickMove(PlayerEntity player, int slotIndex) {
        ItemStack result = ItemStack.EMPTY;
        Slot slot = this.slots.get(slotIndex);

        if (slot.hasStack()) {
            ItemStack original = slot.getStack();
            result = original.copy();
            int containerSize = inventory.size();

            if (slotIndex < containerSize) {
                if (!this.insertItem(original, containerSize, this.slots.size(), true)) {
                    return ItemStack.EMPTY;
                }
            } else if (ProjectStorage.isProject(original)) {
                if (!this.insertItem(original, 0, containerSize, false)) {
                    return ItemStack.EMPTY;
                }
            } else {
                return ItemStack.EMPTY;
            }

            if (original.isEmpty()) {
                slot.setStack(ItemStack.EMPTY);
            } else {
                slot.markDirty();
            }
        }

        return result;
    }

    @Override
    public boolean canUse(PlayerEntity player) {
        if (portfolio.isEmpty()) {
            return true;
        }

        // Закриваємо GUI, якщо портфель зник з інвентаря
        for (int i = 0; i < playerInventory.size(); i++) {
            if (playerInventory.getStack(i) == portfolio) {
                return true;
            }
        }
        return false;
    }

    /** Слот, у який можна покласти тільки Settlement Project. */
    private static class ProjectSlot extends Slot {
        public ProjectSlot(SimpleInventory inventory, int index, int x, int y) {
            super(inventory, index, x, y);
        }

        @Override
        public boolean canInsert(ItemStack stack) {
            return ProjectStorage.isProject(stack);
        }

        @Override
        public int getMaxItemCount() {
            return 1;
        }
    }
}

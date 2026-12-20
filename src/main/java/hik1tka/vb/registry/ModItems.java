package hik1tka.vb.registry;

import hik1tka.vb.VillageBounds;
import hik1tka.vb.item.DocumentFolderItem;
import hik1tka.vb.item.PortfolioItem;
import hik1tka.vb.item.SettlementProjectItem;
import hik1tka.vb.siege.drawing.SiegeDrawingItem;
import hik1tka.vb.siege.drawing.SiegeMachineType;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Rarity;

public final class ModItems {

    public static final Item SETTLEMENT_PROJECT = new SettlementProjectItem(new Item.Settings().maxCount(1).rarity(Rarity.RARE));
    public static final Item DOCUMENT_FOLDER = new DocumentFolderItem(new Item.Settings().maxCount(1).rarity(Rarity.RARE));
    public static final Item PORTFOLIO = new PortfolioItem(new Item.Settings().maxCount(1).rarity(Rarity.RARE));

    // Увага: id "cooper_coin" з помилкою (copper), але змінювати його не можна без alias для старих світів.
    public static final Item COOPER_COIN = new Item(new Item.Settings().maxCount(100).rarity(Rarity.COMMON));
    public static final Item SILVER_COIN = new Item(new Item.Settings().maxCount(100).rarity(Rarity.RARE));
    public static final Item GOLD_COIN = new Item(new Item.Settings().maxCount(100).rarity(Rarity.UNCOMMON));

    /** Одноразовий інструмент збірки облогового верстака: ПКМ по верстаку зі структурою (див. SiegeAssembly). */
    public static final Item SIEGE_TOOL = new Item(new Item.Settings().maxCount(16).rarity(Rarity.UNCOMMON));

    /** Креслення облогової машини: у NBT тримає тип машини, матеріал і прогрес збірки. */
    public static final Item SIEGE_DRAWING = new SiegeDrawingItem(new Item.Settings().maxCount(1).rarity(Rarity.UNCOMMON));

    private ModItems() {
    }

    public static void register() {
        registerItem("settlement_project", SETTLEMENT_PROJECT);
        registerItem("document_folder", DOCUMENT_FOLDER);
        registerItem("portfolio", PORTFOLIO);
        registerItem("cooper_coin", COOPER_COIN);
        registerItem("silver_coin", SILVER_COIN);
        registerItem("gold_coin", GOLD_COIN);
        registerItem("siege_tool", SIEGE_TOOL);
        registerItem("siege_drawing", SIEGE_DRAWING);

        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(entries -> {
            entries.add(SETTLEMENT_PROJECT);
            entries.add(DOCUMENT_FOLDER);
            entries.add(PORTFOLIO);
            entries.add(SIEGE_TOOL);
            entries.add(SIEGE_DRAWING);
            for (SiegeMachineType type : SiegeMachineType.values()) {
                entries.add(SiegeDrawingItem.createStack(type));
            }
        });

        ItemGroupEvents.modifyEntriesEvent(ItemGroups.INGREDIENTS).register(entries -> {
            entries.add(COOPER_COIN);
            entries.add(SILVER_COIN);
            entries.add(GOLD_COIN);
        });
    }

    private static void registerItem(String name, Item item) {
        Registry.register(Registries.ITEM, VillageBounds.id(name), item);
    }
}

package hik1tka.vb.client.screen;

import hik1tka.vb.screen.PortfolioScreenHandler;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

@Environment(EnvType.CLIENT)
public class PortfolioScreen extends HandledScreen<PortfolioScreenHandler> {
    private static final Identifier TEXTURE = new Identifier("minecraft", "textures/gui/container/generic_54.png");
    private final int rows;

    public PortfolioScreen(PortfolioScreenHandler handler, PlayerInventory inventory, Text title) {
        super(handler, inventory, title);
        this.rows = handler.getRows();
        this.backgroundWidth = 176;
        this.backgroundHeight = 114 + rows * 18;
        this.playerInventoryTitleY = this.backgroundHeight - 94;
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        this.renderBackground(context);
        super.render(context, mouseX, mouseY, delta);
        this.drawMouseoverTooltip(context, mouseX, mouseY);
    }

    @Override
    protected void drawBackground(DrawContext context, float delta, int mouseX, int mouseY) {
        int x = (this.width - this.backgroundWidth) / 2;
        int y = (this.height - this.backgroundHeight) / 2;

        // Те саме, що робить ванільний екран скрині: верх зі слотами + низ з інвентарем гравця
        context.drawTexture(TEXTURE, x, y, 0, 0, this.backgroundWidth, rows * 18 + 17);
        context.drawTexture(TEXTURE, x, y + rows * 18 + 17, 0, 126, this.backgroundWidth, 96);

        // Якщо місткість не кратна 9, зафарбовуємо зайві рамки слотів у останньому ряду
        int capacity = this.handler.getCapacity();
        for (int index = capacity; index < rows * PortfolioScreenHandler.SLOTS_PER_ROW; index++) {
            int col = index % PortfolioScreenHandler.SLOTS_PER_ROW;
            int row = index / PortfolioScreenHandler.SLOTS_PER_ROW;
            int slotX = x + 7 + col * 18;
            int slotY = y + 17 + row * 18;
            context.fill(slotX, slotY, slotX + 18, slotY + 18, 0xFFC6C6C6);
        }
    }
}

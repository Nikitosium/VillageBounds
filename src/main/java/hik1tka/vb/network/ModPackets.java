package hik1tka.vb.network;

import hik1tka.vb.VillageBounds;

import net.minecraft.util.Identifier;

/** Ідентифікатори мережевих пакетів мода. */
public final class ModPackets {

    /** C2S: назва нового села (предмет у руці). */
    public static final Identifier SET_VILLAGE_NAME_ID = VillageBounds.id("set_village_name");
    /** S2C: повний список сіл. */
    public static final Identifier SYNC_VILLAGES_ID = VillageBounds.id("sync_villages");
    /** C2S: перейменування села. */
    public static final Identifier RENAME_VILLAGE_ID = VillageBounds.id("rename_village");
    /** C2S: перехід у режим редагування меж. */
    public static final Identifier BEGIN_EDIT_BORDERS_ID = VillageBounds.id("begin_edit_borders");

    private ModPackets() {
    }
}

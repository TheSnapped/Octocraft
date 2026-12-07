package dev.octocraft.town;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * An item requirement written as a string in building JSON: {@code "minecraft:bricks"} for one item, or
 * {@code "#minecraft:planks"} for any item in a tag.
 */
public record ItemReq(String raw, Item item, TagKey<Item> tag) {
    public static final Codec<ItemReq> CODEC = Codec.STRING.comapFlatMap(ItemReq::parse, ItemReq::raw);

    public static DataResult<ItemReq> parse(String s) {
        try {
            if (s.startsWith("#")) {
                return DataResult.success(new ItemReq(s, null, TagKey.create(Registries.ITEM, ResourceLocation.parse(s.substring(1)))));
            }
            ResourceLocation id = ResourceLocation.parse(s);
            if (!BuiltInRegistries.ITEM.containsKey(id)) return DataResult.error(() -> "Unknown item " + s);
            return DataResult.success(new ItemReq(s, BuiltInRegistries.ITEM.get(id), null));
        } catch (Exception e) {
            return DataResult.error(() -> "Bad item '" + s + "': " + e.getMessage());
        }
    }

    public boolean matches(Item i) {
        if (item != null) return item == i;
        return i.builtInRegistryHolder().is(tag);
    }

    /** The items this requirement accepts (for a tag: every item in it). */
    public List<Item> items() {
        if (item != null) return List.of(item);
        List<Item> out = new ArrayList<>();
        for (Holder<Item> h : BuiltInRegistries.ITEM.getTagOrEmpty(tag)) out.add(h.value());
        return out;
    }

    /** An item to show for this requirement. */
    public ItemStack icon() {
        List<Item> items = items();
        return items.isEmpty() ? ItemStack.EMPTY : new ItemStack(items.getFirst());
    }

    public String label() {
        if (item != null) return item.getDescription().getString();
        String p = tag.location().getPath().replace('_', ' ');
        return "Any " + p;
    }
}

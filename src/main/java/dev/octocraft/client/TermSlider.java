package dev.octocraft.client;

import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** An integer slider with a custom label, used for the terms players set on agreements. */
public class TermSlider extends AbstractSliderButton {
    private final int min, max;
    private final IntFunction<Component> label;
    private final IntConsumer onChange;

    public TermSlider(int x, int y, int w, int h, int min, int max, int value, IntFunction<Component> label, IntConsumer onChange) {
        super(x, y, w, h, Component.empty(), (double) (Mth.clamp(value, min, max) - min) / (max - min));
        this.min = min;
        this.max = max;
        this.label = label;
        this.onChange = onChange;
        updateMessage();
    }

    public int intValue() {
        return min + (int) Math.round(value * (max - min));
    }

    @Override
    protected void updateMessage() {
        setMessage(label.apply(intValue()));
    }

    @Override
    protected void applyValue() {
        onChange.accept(intValue());
    }
}

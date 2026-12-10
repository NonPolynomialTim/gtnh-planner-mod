package com.gtnhplanner.mixins;

import java.util.List;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.gtnhplanner.nei.NEIPlanConfig;

import codechicken.nei.Widget;
import codechicken.nei.recipe.GuiRecipeButton;
import codechicken.nei.recipe.IRecipeHandler;
import codechicken.nei.recipe.widget.RecipeGroup;

/**
 * NEI gives a recipe with no result no buttons at all (no +, no star, and no button event for the plan button). A
 * generator's fuel has none, yet the planner adds it as that generator's card, so it gets the plan button alone.
 *
 * <p>
 * NEI before GTNH 2.9.0-RC-2 has no RecipeWidget: {@link Pseudo} lets Mixin skip this there, and those packs simply
 * keep no button on fuel recipes.
 */
@Pseudo
@Mixin(targets = "codechicken.nei.recipe.widget.RecipeWidget", remap = false)
public abstract class RecipeWidgetMixin {

    @Shadow(remap = false)
    @Final
    protected RecipeGroup group;

    @Shadow(remap = false)
    @Final
    protected IRecipeHandler handler;

    @Inject(method = "createButtons", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void gtnhplanner$fuelPlanButton(final int index, final CallbackInfoReturnable<List<GuiRecipeButton>> cir) {
        if (!group.getOutputs(index)
            .isEmpty()) return;
        final Widget self = (Widget) (Object) this;
        final List<GuiRecipeButton> buttons = NEIPlanConfig
            .fuelPageButtons(handler, group.getRecipeIndex(index), self.w, self.h);
        if (buttons != null) cir.setReturnValue(buttons);
    }
}

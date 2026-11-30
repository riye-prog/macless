package dev.riye.toolscreen;

import dev.riye.toolscreen.mixin.CreativeSearchAccess;
import dev.riye.toolscreen.mixin.RecipeSearchAccess;
import dev.riye.toolscreen.mixin.RecipeScreenAccess;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;

public final class SearchInput {
    private SearchInput() {}

    public static boolean active(Screen screen) {
        if (screen instanceof ChatScreen) return true;
        EditBox field;
        if (screen instanceof CreativeSearchAccess creative) {
            field = creative.macless$searchBox();
        } else if (screen instanceof RecipeScreenAccess recipes) {
            var book = recipes.macless$recipeBookComponent();
            if (book == null || !book.isVisible()) return false;
            field = ((RecipeSearchAccess) book).macless$searchBox();
        } else {
            return false;
        }
        return field != null && field.isVisible() && field.isFocused();
    }
}

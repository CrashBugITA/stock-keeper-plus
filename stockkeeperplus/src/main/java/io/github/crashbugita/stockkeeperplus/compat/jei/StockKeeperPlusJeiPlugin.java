package io.github.crashbugita.stockkeeperplus.compat.jei;

import java.util.List;

import io.github.crashbugita.stockkeeperplus.StockKeeperPlus;
import io.github.crashbugita.stockkeeperplus.client.JeiData;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.helpers.IModIdHelper;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;

/** Hands the search what only JEI's runtime knows: the extra mod and item names plugins registered. */
@JeiPlugin
public final class StockKeeperPlusJeiPlugin implements IModPlugin {
	private static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(StockKeeperPlus.MOD_ID, "search");

	@Override
	public ResourceLocation getPluginUid() {
		return UID;
	}

	@Override
	public void onRuntimeAvailable(IJeiRuntime runtime) {
		IModIdHelper modIds = runtime.getJeiHelpers()
			.getModIdHelper();
		IIngredientManager ingredients = runtime.getIngredientManager();
		JeiData.set(modIds::getModAliases, stack -> ingredients.createTypedIngredient(VanillaTypes.ITEM_STACK, stack, true)
			.map(ingredients::getIngredientAliases)
			.orElse(List.of()));
	}

	@Override
	public void onRuntimeUnavailable() {
		JeiData.clear();
	}
}

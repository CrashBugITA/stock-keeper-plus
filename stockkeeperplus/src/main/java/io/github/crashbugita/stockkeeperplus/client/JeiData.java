package io.github.crashbugita.stockkeeperplus.client;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import net.minecraft.world.item.ItemStack;

/**
 * What only JEI's runtime knows and the search needs, filled in by the JEI plugin when JEI is loaded:
 * the extra mod names other mods' JEI plugins add (Create Simulated registers Create Aeronautics and
 * Create Offroad as names of one another, so {@code @aero} finds all three), and the extra item names.
 * Kept free of JEI's classes, so nothing breaks when JEI is not installed.
 */
public final class JeiData {
	private static volatile Function<String, Set<String>> modAliases = id -> Set.of();
	private static volatile Function<ItemStack, Collection<String>> ingredientAliases = stack -> List.of();

	private JeiData() {}

	public static void set(Function<String, Set<String>> modAliases, Function<ItemStack, Collection<String>> ingredientAliases) {
		JeiData.modAliases = modAliases;
		JeiData.ingredientAliases = ingredientAliases;
	}

	public static void clear() {
		set(id -> Set.of(), stack -> List.of());
	}

	static Set<String> modAliases(String modId) {
		try {
			return modAliases.apply(modId);
		} catch (RuntimeException e) {
			return Set.of();
		}
	}

	static Collection<String> ingredientAliases(ItemStack stack) {
		try {
			return ingredientAliases.apply(stack);
		} catch (RuntimeException e) {
			return List.of();
		}
	}
}

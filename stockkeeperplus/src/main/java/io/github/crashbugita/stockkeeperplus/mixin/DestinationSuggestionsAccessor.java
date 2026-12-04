package io.github.crashbugita.stockkeeperplus.mixin;

import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import com.simibubi.create.content.trains.schedule.DestinationSuggestions;

import net.createmod.catnip.data.IntAttached;

/**
 * Exposes the destinations of a suggestion menu: each with a priority (lower comes first) and its text.
 */
@Mixin(DestinationSuggestions.class)
public interface DestinationSuggestionsAccessor {
	@Accessor("viableStations")
	List<IntAttached<String>> stockkeeperplus$getDestinations();
}

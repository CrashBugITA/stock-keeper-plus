package io.github.crashbugita.stockkeeperplus.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import com.simibubi.create.content.logistics.AddressEditBox;
import com.simibubi.create.content.trains.schedule.DestinationSuggestions;

/**
 * Exposes the suggestion menu of Create's address box, to add destinations to it.
 */
@Mixin(AddressEditBox.class)
public interface AddressEditBoxAccessor {
	@Accessor("destinationSuggestions")
	DestinationSuggestions stockkeeperplus$getDestinationSuggestions();
}

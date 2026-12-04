package io.github.crashbugita.stockkeeperplus.mixin;

import java.util.List;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.simibubi.create.content.logistics.stockTicker.CraftableBigItemStack;
import com.simibubi.create.content.logistics.stockTicker.StockKeeperRequestScreen;
import io.github.crashbugita.stockkeeperplus.client.ItemGridCover;
import io.github.crashbugita.stockkeeperplus.client.StockKeeperPlusScreen;

import net.createmod.catnip.data.Couple;
import net.minecraft.client.gui.components.EditBox;

/**
 * While the Factory Gauges tab covers the item grid, nothing above the order row counts as hovered:
 * no item tooltips, no clicks or scroll-wheel amounts on hidden items, no JEI lookups.
 * The order row below and the JEI recipe row stay usable.
 */
@Mixin(StockKeeperRequestScreen.class)
public abstract class StockKeeperRequestScreenMixin {
	@Shadow
	@Final
	Couple<Integer> noneHovered;

	@Shadow
	int orderY;

	@Shadow
	@Final
	int rowHeight;

	@Shadow
	public List<CraftableBigItemStack> recipesToOrder;

	@Inject(method = "getHoveredSlot", at = @At("HEAD"), cancellable = true)
	private void stockkeeperplus$hideCoveredGrid(int x, int y, CallbackInfoReturnable<Couple<Integer>> cir) {
		if (!((Object) this instanceof ItemGridCover cover))
			return;
		if (cover.stockkeeperplus$hidesPoint(x, y)) {
			cir.setReturnValue(noneHovered);
			return;
		}
		if (!cover.stockkeeperplus$coversItemGrid() || y >= orderY)
			return;
		// The JEI recipe row (above the order row) is drawn over the covering tabs too, so it stays usable.
		boolean recipeRow = !recipesToOrder.isEmpty() && y >= orderY - 31 && y < orderY - 31 + rowHeight;
		if (!recipeRow)
			cir.setReturnValue(noneHovered);
	}

	/** Right before an order goes out (after Create's checks), while the order and recipes are still set. */
	@Inject(method = "sendIt", at = @At(value = "INVOKE",
		target = "Lnet/createmod/catnip/platform/services/NetworkHelper;sendToServer(Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;)V"))
	private void stockkeeperplus$beforeOrderSent(CallbackInfo ci) {
		if ((Object) this instanceof StockKeeperPlusScreen screen)
			screen.stockkeeperplus$onOrderSent();
	}

	/**
	 * With the JEI-style search on, Create lists everything as if the search were empty, and the
	 * screen filters the list itself right after (see StockKeeperPlusScreen.postProcessList).
	 */
	@Redirect(method = "refreshSearchResults", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/components/EditBox;getValue()Ljava/lang/String;"))
	private String stockkeeperplus$searchSeenByCreate(EditBox searchBox) {
		if ((Object) this instanceof ItemGridCover cover && cover.stockkeeperplus$filtersSearch())
			return "";
		return searchBox.getValue();
	}
}

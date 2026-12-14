package dev.bazaarscout.hud.logic;

import static dev.bazaarscout.hud.logic.OrderAnalysisTest.check;

import dev.bazaarscout.hud.logic.BazaarChat.Event;
import dev.bazaarscout.hud.logic.BazaarChat.Type;
import dev.bazaarscout.hud.logic.OrderAnalysis.Side;

final class BazaarChatTest {
    private BazaarChatTest() {}

    static void run() {
        Event setup = BazaarChat.parse("§6[Bazaar] §r§7§7Buy Order Setup! §r§a64§r§7x §r§fEnchanted Coal §r§7for §r§61,236.8 coins§r§7.").orElse(null);
        check("setup buy", setup != null && setup.type() == Type.SETUP && setup.side() == Side.BUY
            && setup.item().equals("Enchanted Coal") && setup.units() == 64 && Math.abs(setup.unitPrice() - 19.3) < 1e-9, setup);

        Event sell = BazaarChat.parse("[Bazaar] Sell Offer Setup! 2,240x Enchanted Sugar Cane for 3,584,000 coins.").orElse(null);
        check("setup sell", sell != null && sell.side() == Side.SELL && sell.units() == 2240 && Math.abs(sell.unitPrice() - 1600) < 1e-9, sell);

        Event filled = BazaarChat.parse("[Bazaar] Your Buy Order for 64x Enchanted Coal was filled!").orElse(null);
        check("filled", filled != null && filled.type() == Type.FILLED && filled.side() == Side.BUY && filled.units() == 64, filled);

        Event cancelCoins = BazaarChat.parse("[Bazaar] Cancelled! Refunded 1,236.8 coins from cancelling Buy Order!").orElse(null);
        check("cancel buy", cancelCoins != null && cancelCoins.type() == Type.CANCELLED && cancelCoins.side() == Side.BUY
            && Math.abs(cancelCoins.coins() - 1236.8) < 1e-9, cancelCoins);

        Event cancelItems = BazaarChat.parse("[Bazaar] Cancelled! Refunded 12x Enchanted Coal from cancelling Sell Offer!").orElse(null);
        check("cancel sell", cancelItems != null && cancelItems.side() == Side.SELL && cancelItems.units() == 12
            && cancelItems.item().equals("Enchanted Coal"), cancelItems);

        Event claimBuy = BazaarChat.parse("[Bazaar] Claimed 64x Enchanted Coal worth 1,236.8 coins bought for 19.3 each!").orElse(null);
        BazaarChat.Event flip = BazaarChat.parse("[Bazaar] Order Flipped! 71,000x Prismarine Crystals for 6,205,400 coins of total expected profit.").orElse(null);
        check("order flipped", flip != null && flip.type() == Type.FLIPPED && flip.side() == Side.BUY && flip.units() == 71_000
            && flip.item().equals("Prismarine Crystals"), flip);
        check("claim buy", claimBuy != null && claimBuy.type() == Type.CLAIMED && claimBuy.side() == Side.BUY && claimBuy.units() == 64, claimBuy);

        Event claimSell = BazaarChat.parse("[Bazaar] Claimed 3,539,200 coins from selling 2,240x Enchanted Sugar Cane at 1,600 each!").orElse(null);
        check("claim sell", claimSell != null && claimSell.side() == Side.SELL && claimSell.units() == 2240
            && claimSell.item().equals("Enchanted Sugar Cane"), claimSell);

        Event magma = BazaarChat.parse("§6[Bazaar] §r§7Your §r§6Sell Offer §r§7for §r§a140§r§7x §r§5Silver Magmafish §r§7was filled!").orElse(null);
        check("filled sell (in-game line)", magma != null && magma.type() == Type.FILLED && magma.side() == Side.SELL
            && magma.units() == 140 && magma.item().equals("Silver Magmafish"), magma);

        check("not bazaar", BazaarChat.parse("Your Buy Order for 64x Coal was filled!").isEmpty(), "");
        check("unknown bazaar line", BazaarChat.parse("[Bazaar] Something new!").isEmpty() && BazaarChat.isBazaarLine("§6[Bazaar] Something new!"), "");
    }
}

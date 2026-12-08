package de.vantrex.skysens.client.skyblock.bazaar;

import com.google.gson.annotations.Expose;
import lombok.NoArgsConstructor;

import java.util.HashMap;
import java.util.Map;

/**
 * The bazaar tax rate SkySens last read from the Community Shop, per Minecraft account (Account Upgrades belong to the
 * account, not to a profile), saved to config/skysens/repositories/BazaarTaxRepository.json. Don't rename the class or its
 * fields, they are the file name and the JSON keys. Written only by {@link BazaarTaxTracker}.
 */
@NoArgsConstructor
public class BazaarTaxRepository {

    /** Account uuid to its tax. */
    @Expose
    public Map<String, AccountTax> accounts = new HashMap<>();

    @NoArgsConstructor
    public static class AccountTax {
        /** The rate in percent, e.g. 1.125. */
        @Expose
        public double percent;
        /** When the Community Shop was last read (epoch ms). */
        @Expose
        public long seenAt;
    }

}

package com.rags.pace.core

/**
 * Merchant category codes (ISO 18245). A shop's UPI QR may carry one as "mc", naming its type of business.
 * Codes that say nothing useful about a student's spending are left out, so the payee's name decides.
 */
object MerchantCode {
    /** A code worth keeping. "0000" means the QR has none: a person, or a small shop using a personal QR. */
    fun clean(code: String?): String? = code?.trim()?.takeIf { it.length == 4 && it.all(Char::isDigit) && it != "0000" }

    fun category(code: String?): Category? = when (clean(code)?.toInt()) {
        null -> null
        5441, 5462, 5811, 5812, 5813, 5814 -> Category.FOOD
        5411, 5422, 5451, 5499 -> Category.GROCERIES
        // 3000 to 3999 are individual airlines, car hire firms and hotels.
        in 3000..3999, 4011, 4111, 4112, 4121, 4131, 4411, 4511, 4722, 4784, 4789,
        5541, 5542, 5552, 7011, 7512, 7523 -> Category.TRAVEL
        5200, 5211, 5231, 5251, 5262, 5309, 5310, 5311, 5331, 5399, in 5611..5699, in 5712..5735,
        5931, in 5940..5950, 5977, 5992, 5995, 5999 -> Category.SHOPPING
        4812, 4814, 4816, 4899, 4900, 5815, 5960, 6300, 6513, 7210, 7211, 7216,
        8211, 8220, 8241, 8244, 8249, 8299, 9222, 9311, 9399 -> Category.BILLS
        5816, 7832, 7841, 7922, 7929, 7932, 7933, 7941, 7991, 7993, 7994, 7996, 7998, 7999 -> Category.FUN
        4119, 5122, 5912, 5975, 5976, 7997, 8011, 8021, 8031, in 8041..8043, 8049, 8050, 8062, 8071, 8099 -> Category.HEALTH
        else -> null
    }
}

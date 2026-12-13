package com.ai.tinymodels.core.ads

internal fun collectionAdEligible(count: Int) = count >= 4
internal fun nativeRequestAllowed(eligible: Boolean, online: Boolean, resumed: Boolean, consent: Boolean) =
    eligible && online && resumed && consent

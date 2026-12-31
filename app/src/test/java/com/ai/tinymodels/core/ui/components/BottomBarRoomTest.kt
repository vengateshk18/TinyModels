package com.ai.tinymodels.core.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class BottomBarRoomTest {
    @Test fun theGesturePillNeedsLittleRoom() = assertEquals(20, bottomBarRoom(navigation = 60, tappable = 0, pill = 20))

    @Test fun navigationButtonsKeepAllOfTheirRoom() = assertEquals(126, bottomBarRoom(navigation = 126, tappable = 126, pill = 20))

    @Test fun aHiddenNavigationBarNeedsNone() = assertEquals(0, bottomBarRoom(navigation = 0, tappable = 0, pill = 20))
}

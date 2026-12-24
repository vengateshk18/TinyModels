package com.ai.tinymodels.feature.games

import androidx.lifecycle.SavedStateHandle
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.data.addons.AddOnState
import com.ai.tinymodels.domain.games.GameKind
import com.ai.tinymodels.domain.games.GameLevel
import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.domain.games.GameOutcomes
import com.ai.tinymodels.domain.games.StoredGame
import com.ai.tinymodels.domain.games.chess.ChessGame
import com.ai.tinymodels.domain.games.chess.ChessModel
import com.ai.tinymodels.domain.games.chess.ChessResult
import com.ai.tinymodels.domain.games.chess.ChessReply
import com.ai.tinymodels.domain.games.chess.ChooseChessMove
import com.ai.tinymodels.domain.games.chess.Squares
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChessViewModelTest {
    private val store = FakeGameStore()
    private val opponent = ScriptedOpponent()
    private val replies = ArrayDeque<String>()
    private val choose = mockk<ChooseChessMove> {
        coEvery { this@mockk.invoke(any(), any(), any()) } coAnswers {
            val game = secondArg<ChessGame>()
            replies.removeFirstOrNull()?.let { ChessReply(game.position.move(it)!!, .4f, null) }
        }
        coEvery { best(any()) } answers { firstArg<ChessGame>().position.legalMoves().first() }
    }

    private fun viewModel(id: String = "new") =
        ChessViewModel(SavedStateHandle(mapOf("gameId" to id)), store, noModels(), opponent, choose, mockk { coEvery { observe(any()) } returns flowOf(AddOnState.Ready) })

    private fun test(vararg answers: String, id: String = "new", body: TestScope.(ChessViewModel) -> Unit) = runTest {
        replies += answers
        withViewModel({ viewModel(id) }) { body(it) }
    }

    private fun square(name: String) = Squares.parse(name)!!

    @Test
    fun `a game is saved after every move and the model answers`() = test("e7e5") { vm ->
        vm.start(ChessModel.FILE, playWhite = true, GameLevel.HARD); runCurrent()
        assertEquals(listOf(ChessModel.FILE), opponent.loads)
        vm.move(square("e2"), square("e4")); runCurrent()
        assertEquals("e2e4 e7e5", store.current.position)
        assertEquals(GameKind.CHESS, store.current.kind)
        assertEquals("white:hard", store.current.side)
        assertTrue(vm.state.value.game!!.humanTurn)
    }

    @Test
    fun `playing Black the model opens`() = test("d2d4") { vm ->
        vm.start(ChessModel.FILE, playWhite = false, GameLevel.EASY); runCurrent()
        assertEquals("d2d4", store.current.position)
        assertFalse(vm.state.value.game!!.humanWhite)
    }

    @Test
    fun `illegal moves do nothing`() = test { vm ->
        vm.start(ChessModel.FILE, true, GameLevel.HARD); runCurrent()
        vm.move(square("e2"), square("e5")); runCurrent()
        assertEquals("", store.current.position)
    }

    @Test
    fun `a pawn at the end asks what it should become`() = test { vm ->
        // White's pawn takes on g8 next.
        val moves = "h2h4 g7g5 h4g5 h7h6 g5h6 a7a6 h6h7 a6a5"
        runTestGame(vm, moves)
        vm.move(square("h7"), square("g8")); runCurrent()
        assertEquals(square("h7") to square("g8"), vm.board.value.promoting)
        assertEquals("Nothing is played before the choice", moves, store.current.position)
        replies += "a5a4"
        vm.promote(com.ai.tinymodels.domain.games.chess.PieceKind.KNIGHT); runCurrent()
        assertEquals("$moves h7g8n a5a4", store.current.position)
        assertNull(vm.board.value.promoting)
    }

    private fun TestScope.runTestGame(vm: ChessViewModel, moves: String) {
        val all = moves.split(' ')
        replies.clear(); replies += all.filterIndexed { index, _ -> index % 2 == 1 }
        vm.start(ChessModel.FILE, true, GameLevel.HARD); runCurrent()
        all.filterIndexed { index, _ -> index % 2 == 0 }.forEach { vm.move(square(it.take(2)), square(it.drop(2).take(2))); runCurrent() }
        assertEquals(moves, store.current.position)
    }

    @Test
    fun `take back removes both moves and is saved`() = test("e7e5", "b8c6") { vm ->
        vm.start(ChessModel.FILE, true, GameLevel.HARD); runCurrent()
        vm.move(square("e2"), square("e4")); runCurrent()
        vm.move(square("g1"), square("f3")); runCurrent()
        vm.takeBack(); runCurrent()
        assertEquals("e2e4 e7e5", store.current.position)
        vm.takeBack(); vm.takeBack(); runCurrent()
        assertEquals("", store.current.position)
    }

    @Test
    fun `giving up ends the game as a loss`() = test("e7e5") { vm ->
        vm.start(ChessModel.FILE, true, GameLevel.HARD); runCurrent()
        vm.move(square("e2"), square("e4")); runCurrent()
        vm.resign(); runCurrent()
        assertEquals(ChessResult.BLACK_WINS, vm.state.value.game!!.result)
        assertEquals(GameOutcome.LOSS, GameOutcomes.of(GameKind.CHESS, store.current.side, store.current.position))
    }

    @Test
    fun `a saved game opens where it stopped and the model moves if it is its turn`() {
        store.games.value = listOf(StoredGame("old", GameKind.CHESS, ChessModel.FILE, "white:hard", "e2e4", 1, 1))
        test("e7e5", id = "old") { vm -> assertEquals("e2e4 e7e5", vm.state.value.game!!.encode()) }
    }

    @Test
    fun `the winning chance is the player's and a hint is one legal move`() = test("e7e5") { vm ->
        vm.start(ChessModel.FILE, true, GameLevel.HARD); runCurrent()
        vm.move(square("e2"), square("e4")); runCurrent()
        assertEquals("The model said 40 percent for itself", .6f, vm.board.value.winChance!!, .001f)
        vm.showBestMove(); runCurrent()
        assertNotNull(vm.board.value.hint)
        replies += "a7a6"
        vm.move(square("g1"), square("f3")); runCurrent()
        assertNull("Used up with the next move", vm.board.value.hint)
    }

    @Test
    fun `Tiny shows what happens on the board`() {
        fun game(moves: String) = ChessGame.restore(true, moves)
        assertEquals(TinyMood.THINKING, chessMood(game("e2e4"), GameWork.THINKING))
        assertEquals(TinyMood.CURIOUS, chessMood(game("e2e4 e7e5"), null))
        assertEquals("The model lost something", TinyMood.CONFUSED, chessMood(game("e2e4 d7d5 e4d5"), GameWork.SAVING))
        assertEquals("The model took something", TinyMood.HAPPY, chessMood(game("e2e4 d7d5 e4d5 d8d5"), null))
        assertEquals("You won: Tiny is happy for you", TinyMood.CHEER, chessMood(game("e2e4 e7e5 f1c4 b8c6 d1h5 g8f6 h5f7"), null))
        assertEquals(TinyMood.LOVE, chessMood(game("f2f3 e7e5 g2g4 d8h4"), null))
    }

    @Test
    fun `outcomes for both colours`() {
        val mate = "f2f3 e7e5 g2g4 d8h4"
        assertEquals(GameOutcome.LOSS, GameOutcomes.of(GameKind.CHESS, "white:easy", mate))
        assertEquals(GameOutcome.WIN, GameOutcomes.of(GameKind.CHESS, "black:easy", mate))
        assertEquals(GameOutcome.IN_PROGRESS, GameOutcomes.of(GameKind.CHESS, "white", "e2e4"))
        assertEquals("Damaged rows do not break the list", GameOutcome.IN_PROGRESS, GameOutcomes.of(GameKind.CHESS, "white", "zz"))
    }
}

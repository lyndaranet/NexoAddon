package zone.vao.nexoAddon.capture;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Real JDBC transactions, independent server coordinators; world callbacks are simulated. */
class CaptureProtocolTest {
    private JdbcDataSource db;
    private CaptureStore a,b;
    private CaptureStore.Ball ball;
    private CaptureStore.Capture capture;
    private static String id() { return UUID.randomUUID().toString(); }

    @BeforeEach void setup() throws Exception {
        db=new JdbcDataSource();
        db.setURL("jdbc:h2:mem:"+id()+";MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=5000");
        CaptureTestDb.init(db); a=new CaptureStore(db); a.verify(); b=new CaptureStore(db);
        ball=a.createBall("ball",3,"KEEP",null);
        capture=row(ball,id());
    }
    private CaptureStore.Capture row(CaptureStore.Ball ball,String source) {
        return new CaptureStore.Capture(id(),source,ball.id(),ball.generation(),id(),"farm","world",0,0,
            CaptureStore.State.PREPARED,null,new byte[]{1,2,3});
    }
    private CaptureStore.Attempt attempt(String server) {
        return new CaptureStore.Attempt(id(),capture.id(),id(),server,"world",0,0,"RELEASING");
    }
    private void captured() throws Exception { a.prepare(capture); a.captured(capture.id()); }

    @Test void concurrentServersAndCopiedReferencesSpawnExactlyOnce() throws Exception {
        captured();
        CyclicBarrier barrier=new CyclicBarrier(2);
        AtomicInteger spawns=new AtomicInteger();
        ExecutorService pool=Executors.newFixedThreadPool(2);
        try {
            Callable<Boolean> first=() -> { barrier.await(); return new CaptureService(a).release(attempt("one"),world(spawns)); };
            Callable<Boolean> second=() -> { barrier.await(); return new CaptureService(b).release(attempt("two"),world(spawns)); };
            Future<Boolean> f=pool.submit(first),g=pool.submit(second);
            assertNotEquals(f.get(10,TimeUnit.SECONDS),g.get(10,TimeUnit.SECONDS));
            assertEquals(1,spawns.get());
            assertEquals(CaptureStore.State.RELEASED,a.capture(capture.id()).state());
            assertEquals(2,b.ball(ball.id()).remaining());
            assertEquals(1,b.ball(ball.id()).generation());
        } finally { pool.shutdownNow(); }
    }
    @Test void concurrentCopiesCannotReserveTwoCapturesOnOneBallGeneration() throws Exception {
        CaptureStore.Capture second=row(ball,id());
        a.prepare(capture);
        assertThrows(SQLException.class,() -> b.prepare(second));
        assertNull(b.capture(second.id()));
        assertEquals(capture.id(),b.ball(ball.id()).capture());
    }
    @Test void cooldownFollowsBallAcrossServersAndChanceFailuresWithoutSpendingUses() throws Exception {
        assertTrue(a.cooldown(ball,5,1000));
        assertFalse(b.cooldown(ball,5,5999));
        assertTrue(b.cooldown(ball,5,6000));
        assertEquals(11000,a.ball(ball.id()).nextUse());
        assertEquals(3,a.ball(ball.id()).remaining());
    }
    @Test void catcherBindingIsReservedAtomicallyAndSurvivesCyclesAndCopies() throws Exception {
        assertNull(ball.boundOwner());
        a.prepare(capture,true); a.captured(capture.id());
        assertEquals(capture.owner(),b.ball(ball.id()).boundOwner());
        new CaptureService(a).release(attempt("one"),world(new AtomicInteger()));
        var next=row(b.ball(ball.id()),id());
        assertThrows(SQLException.class,() -> b.prepare(next,true));
        assertNull(a.capture(next.id()));
    }
    @Test void staleSourceUuidCannotBeCapturedAgainEvenAfterRelease() throws Exception {
        captured(); new CaptureService(a).release(attempt("one"),world(new AtomicInteger()));
        var other=a.createBall("ball",2,"KEEP",null);
        assertThrows(SQLException.class,() -> b.prepare(row(other,capture.source())));
        assertNull(b.ball(other.id()).capture());
    }
    @Test void repeatedRequestDoesNotSpawnOrDebitAgain() throws Exception {
        captured(); var op=attempt("one"); AtomicInteger spawns=new AtomicInteger();
        assertTrue(new CaptureService(a).release(op,world(spawns)));
        assertFalse(new CaptureService(b).release(op,world(spawns)));
        assertEquals(1,spawns.get()); assertEquals(2,a.ball(ball.id()).remaining());
    }
    @Test void failedOperationIdIsNeverReused() throws Exception {
        captured(); var op=attempt("one");
        CaptureService.WorldActions w=world(new AtomicInteger());
        doThrow(new IllegalStateException("spawn cancelled")).when(w).spawn();
        assertThrows(IllegalStateException.class,() -> new CaptureService(a).release(op,w));
        assertEquals("FAILED",b.operation(op.id()).state());
        assertFalse(new CaptureService(b).release(op,world(new AtomicInteger())));
        assertEquals(CaptureStore.State.CAPTURED,b.capture(capture.id()).state());
        assertTrue(new CaptureService(b).release(attempt("two"),world(new AtomicInteger())));
    }
    @Test void insertFailureNeverRemovesOriginal() throws Exception {
        DataSource unavailable=mock(DataSource.class);
        when(unavailable.getConnection()).thenThrow(new SQLException("offline"));
        var world=world(new AtomicInteger());
        assertThrows(SQLException.class,() -> new CaptureService(new CaptureStore(unavailable)).capture(capture,world));
        verifyNoInteractions(world);
    }
    @Test void crashAfterSnapshotBeforeRemovalStaysPreparedAcrossNewCoordinator() throws Exception {
        var world=world(new AtomicInteger());
        doThrow(new IllegalStateException("crash")).when(world).removeSource();
        assertThrows(IllegalStateException.class,() -> new CaptureService(a).capture(capture,world));
        assertArrayEquals(capture.payload(),new CaptureStore(db).capture(capture.id()).payload());
        assertEquals(CaptureStore.State.PREPARED,b.source(capture.source()).state());
        assertFalse(new CaptureService(b).release(attempt("two"),world(new AtomicInteger())));
        b.captured(capture.id()); // recovery has proved removal and saved the source chunk
        assertTrue(new CaptureService(a).release(attempt("one"),world(new AtomicInteger())));
    }
    @Test void spawnAbortCleansAndKeepsCaptureAndUses() throws Exception {
        captured(); var world=world(new AtomicInteger());
        doThrow(new IllegalStateException("cancelled")).when(world).spawn();
        assertThrows(IllegalStateException.class,() -> new CaptureService(a).release(attempt("one"),world));
        verify(world).cleanup(); verify(world,never()).activate();
        assertEquals(CaptureStore.State.CAPTURED,b.capture(capture.id()).state());
        assertEquals(3,b.ball(ball.id()).remaining());
    }
    @Test void missingModelAfterPartialAttachmentCleansAllWorldParts() throws Exception {
        captured(); var world=world(new AtomicInteger());
        doThrow(new IllegalStateException("missing renderer")).when(world).attach();
        assertThrows(IllegalStateException.class,() -> new CaptureService(a).release(attempt("one"),world));
        var order=inOrder(world); order.verify(world).spawn(); order.verify(world).attach(); order.verify(world).cleanup(); order.verify(world).save();
        assertEquals(CaptureStore.State.CAPTURED,b.capture(capture.id()).state());
    }
    @Test void incompleteCleanupNeverUnlocksEvenAfterRestartOrAnotherRequest() throws Exception {
        captured(); var world=world(new AtomicInteger()); var op=attempt("one");
        doThrow(new IllegalStateException("model")).when(world).attach();
        doThrow(new IllegalStateException("cleanup")).when(world).cleanup();
        assertThrows(IllegalStateException.class,() -> new CaptureService(a).release(op,world));
        assertEquals(CaptureStore.State.RELEASING,new CaptureStore(db).capture(capture.id()).state());
        assertFalse(new CaptureService(b).release(attempt("two"),world(new AtomicInteger())));
        assertThrows(SQLException.class,() -> b.failed(capture.id(),id())); // stale fencing token
        b.failed(capture.id(),op.id()); // explicit, proved cleanup
        assertTrue(new CaptureService(b).release(attempt("two"),world(new AtomicInteger())));
    }
    @Test void terminalDebitFailureDoesNotDeletePossiblyCommittedSpawnOrRepeatIt() throws Exception {
        captured(); CaptureStore faulty=spy(a);
        doThrow(new SQLException("debit transaction failed")).when(faulty).released(anyString(),anyString());
        var world=world(new AtomicInteger());
        assertThrows(SQLException.class,() -> new CaptureService(faulty).release(attempt("one"),world));
        verify(world,never()).cleanup(); verify(world,never()).activate();
        assertEquals(CaptureStore.State.RELEASING,b.capture(capture.id()).state());
        assertEquals(3,b.ball(ball.id()).remaining());
        assertFalse(new CaptureService(b).release(attempt("two"),world(new AtomicInteger())));
    }
    @Test void commitAcknowledgementLostStillDebitsAndReleasesOnlyOnce() throws Exception {
        captured(); CaptureStore faulty=spy(a);
        doAnswer(call -> { call.callRealMethod(); throw new SQLException("ack lost"); }).when(faulty).released(anyString(),anyString());
        var world=world(new AtomicInteger());
        assertThrows(SQLException.class,() -> new CaptureService(faulty).release(attempt("one"),world));
        verify(world,never()).cleanup();
        assertEquals(CaptureStore.State.RELEASED,b.capture(capture.id()).state());
        assertEquals(2,b.ball(ball.id()).remaining());
        assertFalse(new CaptureService(b).release(attempt("two"),world(new AtomicInteger())));
    }
    @Test void lastUseIsOnlySpentAfterConfirmedRelease() throws Exception {
        ball=a.createBall("premium",1,"DESTROY",null); capture=row(ball,id()); captured();
        var world=world(new AtomicInteger()); doThrow(new IllegalStateException()).when(world).spawn();
        assertThrows(IllegalStateException.class,() -> new CaptureService(a).release(attempt("one"),world));
        assertEquals(1,a.ball(ball.id()).remaining());
        assertTrue(new CaptureService(b).release(attempt("two"),world(new AtomicInteger())));
        assertEquals(0,a.ball(ball.id()).remaining());
        assertEquals("DESTROY",a.ball(ball.id()).onEmpty());
        assertThrows(SQLException.class,() -> a.prepare(row(a.ball(ball.id()),id())));
    }
    @Test void rollbackAfterBallMutationIsAtomicWithTerminalCaptureState() throws Exception {
        captured(); var op=attempt("one"); assertTrue(a.reserve(op));
        // Deliberate DB corruption simulates an accounting precondition failure after state CAS.
        try(Connection c=db.getConnection(); var s=c.prepareStatement("UPDATE nexoaddon.mob_capture_balls SET remaining=0 WHERE id=?")) {
            s.setString(1,ball.id()); s.executeUpdate();
        }
        assertThrows(SQLException.class,() -> a.released(capture.id(),op.id()));
        assertEquals(CaptureStore.State.RELEASING,b.capture(capture.id()).state());
        assertEquals("RELEASING",b.operation(op.id()).state());
    }
    @Test void tombstonesAndPayloadSurviveReopeningRepository() throws Exception {
        captured(); var op=attempt("one"); assertTrue(a.reserve(op));
        CaptureStore restarted=new CaptureStore(db); restarted.verify();
        assertEquals(op.id(),restarted.capture(capture.id()).operation());
        assertEquals(op.target(),restarted.operation(op.id()).target());
        assertFalse(restarted.reserve(attempt("two")));
    }
    private static CaptureService.WorldActions world(AtomicInteger spawns) throws Exception {
        var world=mock(CaptureService.WorldActions.class);
        doAnswer(call -> { spawns.incrementAndGet(); return null; }).when(world).spawn();
        return world;
    }
}

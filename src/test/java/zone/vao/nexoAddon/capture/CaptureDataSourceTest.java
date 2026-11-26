package zone.vao.nexoAddon.capture;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLTimeoutException;
import java.sql.SQLTransientConnectionException;
import java.util.concurrent.CountDownLatch;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

class CaptureDataSourceTest {
    @Test void aLatePoolConnectionIsClosedAndFurtherRequestsFailFast() throws Exception {
        DataSource pool=mock(DataSource.class); Connection late=mock(Connection.class);
        CountDownLatch release=new CountDownLatch(1);
        when(pool.getConnection()).thenAnswer(call -> {
            boolean done=false;
            while(!done) try { release.await(); done=true; } catch(InterruptedException ignored) { }
            return late;
        });
        try(CaptureDataSource bounded=new CaptureDataSource(pool,40)) {
            assertThrows(SQLTransientConnectionException.class,bounded::getConnection);
            assertThrows(SQLTransientConnectionException.class,bounded::getConnection);
            verify(pool,times(1)).getConnection();
            release.countDown(); verify(late,timeout(2000)).close();
        } finally { release.countDown(); }
    }
    @Test void aQueryTimeoutOpensCircuitWithoutChangingSharedPoolSettings() throws Exception {
        DataSource pool=mock(DataSource.class); Connection raw=mock(Connection.class); PreparedStatement statement=mock(PreparedStatement.class);
        when(pool.getConnection()).thenReturn(raw); when(raw.prepareStatement("SELECT 1")).thenReturn(statement);
        when(statement.executeQuery()).thenThrow(new SQLTimeoutException());
        try(CaptureDataSource bounded=new CaptureDataSource(pool,2000); Connection connection=bounded.getConnection()) {
            assertThrows(SQLTimeoutException.class,() -> connection.prepareStatement("SELECT 1").executeQuery());
            assertThrows(SQLTransientConnectionException.class,bounded::getConnection);
            verify(raw).setNetworkTimeout(any(),eq(2000));
            verify(pool,never()).setLoginTimeout(anyInt()); verify(pool,times(1)).getConnection();
        }
        verify(raw).close();
    }
}

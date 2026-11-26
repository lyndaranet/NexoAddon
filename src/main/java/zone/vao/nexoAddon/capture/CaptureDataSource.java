package zone.vao.nexoAddon.capture;

import java.io.PrintWriter;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLRecoverableException;
import java.sql.SQLTimeoutException;
import java.sql.SQLTransientConnectionException;
import java.sql.Statement;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import javax.sql.DataSource;

/** Bounds borrowed DBM connection waits without modifying the shared pool; failures open a short circuit. */
final class CaptureDataSource implements DataSource, AutoCloseable {
    private final DataSource upstream;
    private final ExecutorService connections=Executors.newSingleThreadExecutor(r -> {
        Thread thread=new Thread(r,"mob-capture-connection"); thread.setDaemon(true); return thread;
    });
    private final AtomicLong blockedUntil=new AtomicLong();
    private final long waitMillis;
    CaptureDataSource(DataSource upstream) { this(upstream,250); }
    CaptureDataSource(DataSource upstream,long waitMillis) { this.upstream=upstream; this.waitMillis=waitMillis; }

    @Override public Connection getConnection() throws SQLException {
        if (System.nanoTime()<blockedUntil.get()) throw new SQLTransientConnectionException("Capture DB circuit open");
        AtomicBoolean abandoned=new AtomicBoolean();
        AtomicReference<Connection> acquired=new AtomicReference<>();
        Future<Connection> future=connections.submit(() -> {
            Connection c=upstream.getConnection(); acquired.set(c);
            if (abandoned.get()) { close(acquired.getAndSet(null)); throw new SQLException("Abandoned DB connection"); }
            // Hikari restores the original network timeout when the borrowed connection is returned.
            c.setNetworkTimeout(connections,2000);
            return c;
        });
        try {
            Connection c=future.get(waitMillis,TimeUnit.MILLISECONDS);
            acquired.compareAndSet(c,null);
            return proxy(Connection.class,c);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt(); throw new SQLTransientConnectionException("Interrupted DB acquisition",e);
        } catch (ExecutionException | TimeoutException e) {
            blockedUntil.set(System.nanoTime()+TimeUnit.SECONDS.toNanos(5));
            throw new SQLTransientConnectionException("DBM connection unavailable within "+waitMillis+"ms",e);
        } finally {
            abandoned.set(true);
            close(acquired.getAndSet(null));
            if (!future.isDone()) future.cancel(true);
        }
    }
    @SuppressWarnings("unchecked") private <T> T proxy(Class<T> type,T target) {
        return (T)Proxy.newProxyInstance(CaptureDataSource.class.getClassLoader(),new Class<?>[]{type},(p,method,args) -> {
            try {
                Object value=method.invoke(target,args);
                if (value instanceof PreparedStatement s) return proxy(PreparedStatement.class,s);
                if (value instanceof Statement s) return proxy(Statement.class,s);
                return value;
            } catch (InvocationTargetException failure) {
                Throwable cause=failure.getCause();
                if (cause instanceof SQLException sql && (sql instanceof SQLTimeoutException || sql instanceof SQLRecoverableException
                    || sql instanceof SQLTransientConnectionException || sql instanceof SQLNonTransientConnectionException
                    || (sql.getSQLState()!=null && (sql.getSQLState().startsWith("08") || sql.getSQLState().startsWith("HYT")))))
                    blockedUntil.set(System.nanoTime()+TimeUnit.SECONDS.toNanos(5));
                throw cause;
            }
        });
    }
    private static void close(Connection c) { if(c!=null) try { c.close(); } catch(SQLException ignored) { } }
    @Override public void close() { connections.shutdownNow(); }
    @Override public Connection getConnection(String u,String p) throws SQLException { throw new SQLFeatureNotSupportedException(); }
    @Override public PrintWriter getLogWriter() throws SQLException { return upstream.getLogWriter(); }
    @Override public void setLogWriter(PrintWriter writer) throws SQLException { throw new SQLFeatureNotSupportedException(); }
    @Override public int getLoginTimeout() { return 1; }
    @Override public void setLoginTimeout(int timeout) throws SQLException { throw new SQLFeatureNotSupportedException(); }
    @Override public Logger getParentLogger() { return Logger.getLogger("mob_capture"); }
    @Override public <T> T unwrap(Class<T> type) throws SQLException { if(type.isInstance(this)) return type.cast(this); throw new SQLException("Not a wrapper for "+type); }
    @Override public boolean isWrapperFor(Class<?> type) { return type.isInstance(this); }
}

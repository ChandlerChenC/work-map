package com.workmap.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

import javax.sql.DataSource;
import java.io.PrintWriter;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * 可热切换的 SQLite 数据源代理。
 * 热恢复时关闭旧连接池、原子替换 .db 文件并重建连接池，全程无需重启 JVM。
 */
public class ReloadableDataSource implements DataSource {

    private static final Logger log = LoggerFactory.getLogger(ReloadableDataSource.class);

    private final Path dbFile;
    private final int poolSize;
    private final ReentrantReadWriteLock swapLock = new ReentrantReadWriteLock(true);

    private volatile HikariDataSource delegate;
    private volatile boolean swapping = false;

    public ReloadableDataSource(Path dbFile, int poolSize) {
        this.dbFile = dbFile.toAbsolutePath().normalize();
        this.poolSize = Math.max(1, poolSize);
    }

    public void initialize() throws SQLException {
        swapLock.writeLock().lock();
        try {
            delegate = buildPool();
        } finally {
            swapLock.writeLock().unlock();
        }
    }

    private HikariDataSource buildPool() throws SQLException {
        try {
            SQLiteConfig cfg = new SQLiteConfig();
            cfg.setJournalMode(SQLiteConfig.JournalMode.WAL);
            cfg.setSynchronous(SQLiteConfig.SynchronousMode.NORMAL);
            cfg.enforceForeignKeys(true);
            cfg.setBusyTimeout(5000);

            SQLiteDataSource sqlite = new SQLiteDataSource(cfg);
            sqlite.setUrl("jdbc:sqlite:" + dbFile.toString().replace('\\', '/'));

            HikariConfig hc = new HikariConfig();
            hc.setPoolName("workmap-sqlite");
            hc.setDataSource(sqlite);
            hc.setMaximumPoolSize(poolSize);
            hc.setMinimumIdle(1);
            hc.setConnectionTimeout(10_000);
            hc.setAutoCommit(true);
            hc.setConnectionTestQuery("SELECT 1");
            return new HikariDataSource(hc);
        } catch (Exception e) {
            throw new SQLException("初始化 SQLite 连接池失败: " + e.getMessage(), e);
        }
    }

    public Path dbFile() {
        return dbFile;
    }

    /**
     * 原子热替换主库文件并重建连接池。调用方负责先做安全检查与兜底备份。
     */
    public void swapTo(Path newDbFile) throws SQLException {
        swapLock.writeLock().lock();
        try {
            swapping = true;
            HikariDataSource old = delegate;
            delegate = null;
            if (old != null) {
                old.close();
            }
            Files.copy(newDbFile, dbFile, StandardCopyOption.REPLACE_EXISTING);
            Files.deleteIfExists(Path.of(dbFile + "-wal"));
            Files.deleteIfExists(Path.of(dbFile + "-shm"));
            delegate = buildPool();
            try (Connection c = delegate.getConnection()) {
                // 新库健康检查
                c.createStatement().execute("PRAGMA journal_mode=WAL");
            }
            log.warn("数据库热恢复完成，已切换至 {}", newDbFile);
        } catch (Exception e) {
            throw new SQLException("热恢复切换数据库失败: " + e.getMessage(), e);
        } finally {
            swapping = false;
            swapLock.writeLock().unlock();
        }
    }

    private HikariDataSource current() throws SQLException {
        if (swapping) {
            throw new SQLException("数据库正在热恢复，请稍后重试");
        }
        HikariDataSource ds = delegate;
        if (ds == null || ds.isClosed()) {
            throw new SQLException("数据源不可用");
        }
        return ds;
    }

    @Override
    public Connection getConnection() throws SQLException {
        swapLock.readLock().lock();
        try {
            return current().getConnection();
        } finally {
            swapLock.readLock().unlock();
        }
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return getConnection();
    }

    @Override
    public PrintWriter getLogWriter() throws SQLException {
        return current().getLogWriter();
    }

    @Override
    public void setLogWriter(PrintWriter out) throws SQLException {
        current().setLogWriter(out);
    }

    @Override
    public void setLoginTimeout(int seconds) throws SQLException {
        current().setLoginTimeout(seconds);
    }

    @Override
    public int getLoginTimeout() throws SQLException {
        return current().getLoginTimeout();
    }

    @Override
    public java.util.logging.Logger getParentLogger() {
        return java.util.logging.Logger.getLogger("com.workmap.sqlite");
    }

    @Override
    public <T> T unwrap(Class<T> iface) throws SQLException {
        if (iface.isInstance(this)) {
            return iface.cast(this);
        }
        return current().unwrap(iface);
    }

    @Override
    public boolean isWrapperFor(Class<?> iface) throws SQLException {
        return iface.isInstance(this) || current().isWrapperFor(iface);
    }

    public void close() {
        swapLock.writeLock().lock();
        try {
            HikariDataSource ds = delegate;
            if (ds != null) {
                try (Connection conn = ds.getConnection();
                     Statement st = conn.createStatement()) {
                    st.execute("PRAGMA wal_checkpoint(TRUNCATE)");
                    log.info("优雅停机：WAL 已合并落盘至主数据库文件");
                } catch (Exception e) {
                    log.warn("WAL checkpoint 失败: {}", e.getMessage());
                }
                ds.close();
            }
        } finally {
            swapLock.writeLock().unlock();
        }
    }
}
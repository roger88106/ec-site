package com.ecsite.support.config;

import org.testcontainers.postgresql.PostgreSQLContainer;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.regex.Pattern;

/**
 * テストの PostgreSQL の中のデータベースを作る補助
 */
public final class TestDatabases {

    /**
     * データベースの名前に使える形
     *
     * <p>SQL の識別子としてそのまま書ける、小文字・数字・アンダースコアだけの名前。
     */
    private static final Pattern NAME = Pattern.compile("[a-z_][a-z0-9_]*");

    /**
     * インスタンスを作らない。
     */
    private TestDatabases() {
    }

    /**
     * コンテナの中に、指定の名前のデータベースを作る。同じ名前があれば、作らずにそのまま使う。
     *
     * <p>名前は SQL に直接書くので、小文字・数字・アンダースコアだけの名前を受け付ける。
     *
     * @param postgres PostgreSQL コンテナ
     * @param name     データベースの名前
     * @throws IllegalArgumentException 名前が SQL の識別子として使えない
     * @throws SQLException             データベースを作れない
     */
    public static void createIfAbsent(PostgreSQLContainer postgres, String name) throws SQLException {
        if (!NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("データベースの名前に使えない: " + name);
        }
        try (var connection = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
             var statement = connection.createStatement()) {
            try (var result = statement.executeQuery("SELECT 1 FROM pg_database WHERE datname = '" + name + "'")) {
                if (result.next()) {
                    return;
                }
            }
            statement.execute("CREATE DATABASE " + name);
        }
    }

    /**
     * コンテナの中の、指定の名前のデータベースの JDBC URL を返す。
     *
     * @param postgres PostgreSQL コンテナ
     * @param name     データベースの名前
     * @return JDBC URL
     */
    public static String jdbcUrl(PostgreSQLContainer postgres, String name) {
        return "jdbc:postgresql://%s:%d/%s".formatted(postgres.getHost(),
                postgres.getMappedPort(PostgreSQLContainer.POSTGRESQL_PORT), name);
    }
}

package com.medusa.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.medusa.contracts.organization.OrganizationCalendar;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Organization time zones, and the business date modules get from them. */
@Testcontainers(disabledWithoutDocker = true)
class OrganizationCalendarIT {

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static OrganizationCalendar calendar;

    @BeforeAll
    static void start() {
        app = TestInstance.start(
                POSTGRES,
                "--spring.profiles.active=dev",
                "--medusa.instance.id=acme",
                "--medusa.instance.public-base-url=https://acme.medusa.example",
                "--medusa.development.admin-password=" + TestApi.PASSWORD,
                "--medusa.development.organization-time-zone=Asia/Kolkata");
        jdbc = app.getBean(JdbcClient.class);
        calendar = app.getBean(OrganizationCalendar.class);
    }

    @AfterAll
    static void stop() {
        if (app != null) {
            app.close();
        }
    }

    @Test
    void theDevelopmentOrganizationGetsTheConfiguredTimeZone() {
        assertThat(calendar.timeZone(organization("default"))).isEqualTo(ZoneId.of("Asia/Kolkata"));
    }

    @Test
    void organizationsWithoutATimeZoneWorkInUtc() {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                insert into organizations (id, code, name, active, created_at, updated_at)
                values (:id, 'older', 'Older', true, now(), now())""").param("id", id).update();
        assertThat(calendar.timeZone(id)).isEqualTo(ZoneId.of("UTC"));
    }

    @Test
    void todayIsTheDateInTheOrganizationsTimeZone() {
        // Fourteen hours ahead of UTC and eleven behind: on most of every day the two dates differ.
        UUID ahead = organizationIn("ahead", "Pacific/Kiritimati");
        UUID behind = organizationIn("behind", "Pacific/Pago_Pago");

        assertThat(calendar.today(ahead)).isIn(around("Pacific/Kiritimati"));
        assertThat(calendar.today(behind)).isIn(around("Pacific/Pago_Pago"));
    }

    @Test
    void anUnknownOrganizationIsRefused() {
        assertThatThrownBy(() -> calendar.today(UUID.randomUUID()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static UUID organization(String code) {
        return jdbc.sql("select id from organizations where code = :code").param("code", code)
                .query(UUID.class).single();
    }

    private static UUID organizationIn(String code, String zone) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                insert into organizations (id, code, name, active, time_zone, created_at, updated_at)
                values (:id, :code, :code, true, :zone, now(), now())""")
                .param("id", id).param("code", code).param("zone", zone).update();
        return id;
    }

    /** Today in the zone, and tomorrow in case the test runs across midnight there. */
    private static LocalDate[] around(String zone) {
        LocalDate today = LocalDate.now(ZoneId.of(zone));
        return new LocalDate[] {today, today.plusDays(1)};
    }
}

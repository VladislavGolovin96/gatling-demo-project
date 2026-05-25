package demo;

import io.gatling.javaapi.core.*;
import io.gatling.javaapi.http.*;

import java.time.Duration;

import static io.gatling.javaapi.core.CoreDsl.*;
import static io.gatling.javaapi.http.HttpDsl.*;

/**
 * Demo simulation for the Load Testing Platform.
 *
 * Reads the test type from the JVM system property "-DtestType=SMOKE|LOAD|STRESS|SPIKE|RELIABILITY"
 * passed by execution-service at runtime.
 *
 * Target: https://jsonplaceholder.typicode.com — a public REST API, always available.
 */
public class ApiSimulation extends Simulation {

    // ── HTTP config ──────────────────────────────────────────────────────────

    private final HttpProtocolBuilder httpProtocol = http
            .baseUrl("https://jsonplaceholder.typicode.com")
            .acceptHeader("application/json")
            .contentTypeHeader("application/json");

    // ── Scenario ─────────────────────────────────────────────────────────────

    private final ScenarioBuilder scn = scenario("API Scenario")
            .exec(
                http("GET /posts")
                    .get("/posts")
                    .check(status().is(200))
            )
            .pause(Duration.ofMillis(500))
            .exec(
                http("GET /posts/1")
                    .get("/posts/1")
                    .check(status().is(200))
                    .check(jmesPath("id").ofInt().is(1))
            )
            .pause(Duration.ofMillis(300))
            .exec(
                http("POST /posts")
                    .post("/posts")
                    .body(StringBody("""
                            {"title":"load test","body":"demo","userId":1}
                            """))
                    .check(status().is(201))
            );

    // ── Load profile by testType ─────────────────────────────────────────────

    {
        String testType = System.getProperty("testType", "SMOKE");

        PopulationBuilder population = switch (testType) {
            case "LOAD" ->
                // Steady load: ramp to 20 users over 1 min, hold for 3 min
                scn.injectOpen(
                    rampUsers(20).during(Duration.ofMinutes(1)),
                    constantUsersPerSec(20).during(Duration.ofMinutes(3))
                );
            case "STRESS" ->
                // Stress: keep ramping until something breaks
                scn.injectOpen(
                    rampUsersPerSec(1).to(50).during(Duration.ofMinutes(5))
                );
            case "SPIKE" ->
                // Spike: normal load, sudden spike, back to normal
                scn.injectOpen(
                    constantUsersPerSec(5).during(Duration.ofSeconds(30)),
                    stressPeakUsers(100).during(Duration.ofSeconds(15)),
                    constantUsersPerSec(5).during(Duration.ofSeconds(30))
                );
            case "RELIABILITY" ->
                // Reliability: light constant load for a long time
                scn.injectOpen(
                    constantUsersPerSec(5).during(Duration.ofMinutes(10))
                );
            default ->
                // SMOKE: single user, just verify everything works
                scn.injectOpen(atOnceUsers(1));
        };

        setUp(population).protocols(httpProtocol)
                .assertions(
                    global().responseTime().percentile(95).lt(2000),
                    global().successfulRequests().percent().gt(99.0)
                );
    }
}

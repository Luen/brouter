package btools.server;


import org.json.JSONObject;
import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.ClassRule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.Socket;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

public class RouteServerTest {
  private static final String host = "localhost";
  private static final String port = "17777";
  private static final String baseUrl = "http://" + host + ":" + port + "/";

  @ClassRule
  public static TemporaryFolder profileDir = new TemporaryFolder();

  @BeforeClass
  public static void setupServer() throws IOException, InterruptedException, URISyntaxException {
    File workingDir = new File(".").getCanonicalFile();
    File segmentDir = new File(workingDir, "../brouter-map-creator/build/resources/test/tmp/segments");
    File profileSourceDir = new File(workingDir, "../misc/profiles2");
    // Copy required files to temporary dir because profile upload will create files
    Files.copy(Paths.get(profileSourceDir.getAbsolutePath(), "lookups.dat"), Paths.get(profileDir.getRoot().getAbsolutePath(), "lookups.dat"));
    Files.copy(Paths.get(profileSourceDir.getAbsolutePath(), "trekking.brf"), Paths.get(profileDir.getRoot().getAbsolutePath(), "trekking.brf"));
    String customProfileDir = "custom";

    Runnable runnable = () -> {
      try {
        RouteServer.main(new String[]{segmentDir.getAbsolutePath(), profileDir.getRoot().getAbsolutePath(), customProfileDir, port, "1"});
      } catch (Exception e) {
        e.printStackTrace(System.out);
      }
    };

    Thread thread = new Thread(runnable);
    thread.start();

    // Busy-wait for server startup
    URL requestUrl = new URI(baseUrl).toURL();
    HttpURLConnection httpConnection = (HttpURLConnection) requestUrl.openConnection();
    for (int i = 20; i >= 0; i--) {
      try {
        httpConnection.setConnectTimeout(1000);
        httpConnection.connect();
        break;
      } catch (ConnectException e) {
        if (i == 0) {
          throw e;
        }
        Thread.sleep(100);
      }
    }
  }

  @Test
  public void defaultRouteTrekking() throws IOException, URISyntaxException {
    URL requestUrl = new URI(baseUrl + "brouter?lonlats=8.723037,50.000491%7C8.712737,50.002899&nogos=&profile=trekking&alternativeidx=0&format=geojson").toURL();

    HttpURLConnection httpConnection = (HttpURLConnection) requestUrl.openConnection();
    httpConnection.connect();

    Assert.assertEquals(HttpURLConnection.HTTP_OK, httpConnection.getResponseCode());

    InputStream inputStream = httpConnection.getInputStream();
    JSONObject geoJson = new JSONObject(new String(inputStream.readAllBytes(), StandardCharsets.UTF_8));
    Assert.assertEquals("1169", geoJson.query("/features/0/properties/track-length"));
    Assert.assertEquals("-15", geoJson.query("/features/0/properties/plain-ascend"));
    Assert.assertEquals("4", geoJson.query("/features/0/properties/filtered ascend"));
  }

  @Test
  public void routeRequestFromPostBody() throws IOException, URISyntaxException {
    System.setProperty("usePOSTRequests", "true");
    try {
      URL requestUrl = new URI(baseUrl + "brouter").toURL();
      HttpURLConnection httpConnection = (HttpURLConnection) requestUrl.openConnection();

      httpConnection.setRequestMethod("POST");
      httpConnection.setDoOutput(true);
      httpConnection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
      String requestBody = "lonlats=8.723037,50.000491%7C8.712737,50.002899&profile=trekking&alternativeidx=0&format=geojson";
      try (OutputStream outputStream = httpConnection.getOutputStream()) {
        outputStream.write(requestBody.getBytes(StandardCharsets.UTF_8));
      }

      Assert.assertEquals(HttpURLConnection.HTTP_OK, httpConnection.getResponseCode());

      InputStream inputStream = httpConnection.getInputStream();
      JSONObject geoJson = new JSONObject(new String(inputStream.readAllBytes(), StandardCharsets.UTF_8));
      Assert.assertEquals("1169", geoJson.query("/features/0/properties/track-length"));
    } finally {
      System.clearProperty("usePOSTRequests");
    }
  }

  @Test
  public void largePolygonRequestFromPutBody() throws IOException, URISyntaxException {
    System.setProperty("usePOSTRequests", "true");
    try {
      URL requestUrl = new URI(baseUrl + "brouter").toURL();
      HttpURLConnection httpConnection = (HttpURLConnection) requestUrl.openConnection();

      httpConnection.setRequestMethod("PUT");
      httpConnection.setDoOutput(true);
      httpConnection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
      String requestBody = "lonlats=8.723037,50.000491%7C8.712737,50.002899&profile=trekking&alternativeidx=0&format=geojson&polygons=" + buildLargePolygon();
      try (OutputStream outputStream = httpConnection.getOutputStream()) {
        outputStream.write(requestBody.getBytes(StandardCharsets.UTF_8));
      }

      Assert.assertEquals(HttpURLConnection.HTTP_OK, httpConnection.getResponseCode());

      InputStream inputStream = httpConnection.getInputStream();
      JSONObject geoJson = new JSONObject(new String(inputStream.readAllBytes(), StandardCharsets.UTF_8));
      Assert.assertEquals("1169", geoJson.query("/features/0/properties/track-length"));
    } finally {
      System.clearProperty("usePOSTRequests");
    }
  }

  @Test
  public void postRequestDisabledByDefault() throws IOException, URISyntaxException {
    System.clearProperty("usePOSTRequests");
    URL requestUrl = new URI(baseUrl + "brouter").toURL();
    HttpURLConnection httpConnection = (HttpURLConnection) requestUrl.openConnection();

    httpConnection.setRequestMethod("POST");
    httpConnection.setDoOutput(true);
    httpConnection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
    String requestBody = "lonlats=8.723037,50.000491%7C8.712737,50.002899&profile=trekking&alternativeidx=0&format=geojson";
    try (OutputStream outputStream = httpConnection.getOutputStream()) {
      outputStream.write(requestBody.getBytes(StandardCharsets.UTF_8));
    }

    Assert.assertEquals(HttpURLConnection.HTTP_BAD_METHOD, httpConnection.getResponseCode());
  }

  @Test
  public void overrideParameter() throws IOException, URISyntaxException {
    URL requestUrl = new URI(baseUrl + "brouter?lonlats=8.723037,50.000491%7C8.712737,50.002899&nogos=&profile=trekking&alternativeidx=0&format=geojson&profile:avoid_unsafe=1").toURL();
    HttpURLConnection httpConnection = (HttpURLConnection) requestUrl.openConnection();
    httpConnection.connect();

    Assert.assertEquals(HttpURLConnection.HTTP_OK, httpConnection.getResponseCode());

    InputStream inputStream = httpConnection.getInputStream();
    JSONObject geoJson = new JSONObject(new String(inputStream.readAllBytes(), StandardCharsets.UTF_8));
    Assert.assertEquals("1455", geoJson.query("/features/0/properties/track-length"));
  }

  @Test
  public void voiceHints() throws IOException, URISyntaxException {
    URL requestUrl = new URI(baseUrl + "brouter?lonlats=8.705796,50.003124%7C8.705859,50.0039599&nogos=&profile=trekking&alternativeidx=0&format=geojson&timode=2").toURL();
    HttpURLConnection httpConnection = (HttpURLConnection) requestUrl.openConnection();
    httpConnection.connect();

    Assert.assertEquals(HttpURLConnection.HTTP_OK, httpConnection.getResponseCode());

    InputStream inputStream = httpConnection.getInputStream();
    JSONObject geoJson = new JSONObject(new String(inputStream.readAllBytes(), StandardCharsets.UTF_8));
    Assert.assertEquals(2, geoJson.query("/features/0/properties/voicehints/0/1")); // TL
  }

  @Test
  public void directRoutingFirst() throws IOException, URISyntaxException {
    URL requestUrl = new URI(baseUrl + "brouter?lonlats=8.718354,50.001514%7C8.718917,50.001361%7C8.716986,50.000105%7C8.718306,50.00145&nogos=&profile=trekking&alternativeidx=0&format=geojson&straight=0&timode=3").toURL();
    HttpURLConnection httpConnection = (HttpURLConnection) requestUrl.openConnection();
    httpConnection.connect();

    Assert.assertEquals(HttpURLConnection.HTTP_OK, httpConnection.getResponseCode());

    InputStream inputStream = httpConnection.getInputStream();
    JSONObject geoJson = new JSONObject(new String(inputStream.readAllBytes(), StandardCharsets.UTF_8));
    Assert.assertEquals("505", geoJson.query("/features/0/properties/track-length"));
  }

  @Test
  public void directRoutingLast() throws IOException, URISyntaxException {
    URL requestUrl = new URI(baseUrl + "brouter?lonlats=8.718306,50.00145%7C8.717464,50.000405%7C8.718917,50.001361%7C8.718354,50.001514&nogos=&profile=trekking&alternativeidx=0&format=geojson&straight=2&timode=3").toURL();
    HttpURLConnection httpConnection = (HttpURLConnection) requestUrl.openConnection();
    httpConnection.connect();

    Assert.assertEquals(HttpURLConnection.HTTP_OK, httpConnection.getResponseCode());

    InputStream inputStream = httpConnection.getInputStream();
    JSONObject geoJson = new JSONObject(new String(inputStream.readAllBytes(), StandardCharsets.UTF_8));
    Assert.assertEquals("506", geoJson.query("/features/0/properties/track-length"));
  }

  @Test
  public void directRoutingMiddle() throws IOException, URISyntaxException {
    URL requestUrl = new URI(baseUrl + "brouter?lonlats=8.718539,50.006581%7C8.718198,50.006065,d%7C8.71785,50.006034%7C8.7169,50.004456&nogos=&profile=trekking&alternativeidx=0&format=geojson&timode=3").toURL();
    HttpURLConnection httpConnection = (HttpURLConnection) requestUrl.openConnection();
    httpConnection.connect();

    Assert.assertEquals(HttpURLConnection.HTTP_OK, httpConnection.getResponseCode());

    InputStream inputStream = httpConnection.getInputStream();
    JSONObject geoJson = new JSONObject(new String(inputStream.readAllBytes(), StandardCharsets.UTF_8));
    Assert.assertEquals("347", geoJson.query("/features/0/properties/track-length"));
  }

  @Test
  public void misplacedPoints() throws IOException, URISyntaxException {
    URL requestUrl = new URI(baseUrl + "brouter?lonlats=8.708678,49.999188%7C8.71145,49.999761%7C8.715801,50.00065&nogos=&profile=trekking&alternativeidx=0&format=geojson&profile:correctMisplacedViaPoints=1&timode=3").toURL();
    HttpURLConnection httpConnection = (HttpURLConnection) requestUrl.openConnection();
    httpConnection.connect();

    Assert.assertEquals(HttpURLConnection.HTTP_OK, httpConnection.getResponseCode());

    InputStream inputStream = httpConnection.getInputStream();
    JSONObject geoJson = new JSONObject(new String(inputStream.readAllBytes(), StandardCharsets.UTF_8));
    Assert.assertEquals("546", geoJson.query("/features/0/properties/track-length"));
  }

  @Test
  public void misplacedPointsRoundabout() throws IOException, URISyntaxException {
    URL requestUrl = new URI(baseUrl + "brouter?lonlats=8.699487,50.001257%7C8.701569,50.000092%7C8.704873,49.998898&nogos=&profile=trekking&alternativeidx=0&format=geojson&profile:correctMisplacedViaPoints=1&timode=3").toURL();
    HttpURLConnection httpConnection = (HttpURLConnection) requestUrl.openConnection();
    httpConnection.connect();

    Assert.assertEquals(HttpURLConnection.HTTP_OK, httpConnection.getResponseCode());

    InputStream inputStream = httpConnection.getInputStream();
    JSONObject geoJson = new JSONObject(new String(inputStream.readAllBytes(), StandardCharsets.UTF_8));
    Assert.assertEquals("482", geoJson.query("/features/0/properties/track-length"));
  }

  @Test
  public void uploadValidProfile() throws IOException, URISyntaxException {
    URL requestUrl = new URI(baseUrl + "brouter/profile").toURL();
    HttpURLConnection httpConnection = (HttpURLConnection) requestUrl.openConnection();

    httpConnection.setRequestMethod("POST");
    httpConnection.setDoOutput(true);
    String dummyProfile = "---context:global   # following code refers to global config\n" +
      "\n" +
      "# this prevents suppression of unused tags, so they are visibly in the data tab\n" +
      "assign processUnusedTags = true\n" +
      "assign validForFoot = true\n" +
      "\n" +
      "---context:way   # following code refers to way-tags\n" +
      "\n" +
      "assign costfactor\n" +
      "  switch and highway= not route=ferry  100000 1\n" +
      "\n" +
      "---context:node  # following code refers to node tags\n" +
      "assign initialcost = 0\n";
    try (OutputStream outputStream = httpConnection.getOutputStream()) {
      outputStream.write(dummyProfile.getBytes(StandardCharsets.UTF_8));
    }

    Assert.assertEquals(HttpURLConnection.HTTP_OK, httpConnection.getResponseCode());
    InputStream inputStream = httpConnection.getInputStream();
    String response = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
    JSONObject jsonResponse = new JSONObject(response);
    Assert.assertTrue(jsonResponse.query("/profileid").toString().startsWith("custom_"));
    Assert.assertFalse(jsonResponse.has("error"));
  }

  @Test
  public void uploadInvalidProfile() throws IOException, URISyntaxException {
    URL requestUrl = new URI(baseUrl + "brouter/profile").toURL();
    HttpURLConnection httpConnection = (HttpURLConnection) requestUrl.openConnection();

    httpConnection.setRequestMethod("POST");
    httpConnection.setDoOutput(true);
    String invalidProfile = "";
    try (OutputStream outputStream = httpConnection.getOutputStream()) {
      outputStream.write(invalidProfile.getBytes(StandardCharsets.UTF_8));
    }

    // It would be better if RouteServer would return "400 Bad Request"
    Assert.assertEquals(HttpURLConnection.HTTP_OK, httpConnection.getResponseCode());
    InputStream inputStream = httpConnection.getInputStream();
    String response = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
    JSONObject jsonResponse = new JSONObject(response);
    // Returns profileid, but profile isn't valid
    Assert.assertTrue(jsonResponse.query("/profileid").toString().startsWith("custom_"));
    Assert.assertTrue(jsonResponse.has("error"));
  }

  @Test
  public void robots() throws IOException, URISyntaxException {
    URL requestUrl = new URI(baseUrl + "robots.txt").toURL();
    HttpURLConnection httpConnection = (HttpURLConnection) requestUrl.openConnection();
    httpConnection.connect();

    Assert.assertEquals(HttpURLConnection.HTTP_OK, httpConnection.getResponseCode());

    String content = new String(httpConnection.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    Assert.assertTrue(content.contains("Disallow: /"));
  }

  @Test
  public void invalidUrl() throws IOException, URISyntaxException {
    URL requestUrl = new URI(baseUrl + "invalid").toURL();
    HttpURLConnection httpConnection = (HttpURLConnection) requestUrl.openConnection();
    httpConnection.connect();

    Assert.assertEquals(HttpURLConnection.HTTP_NOT_FOUND, httpConnection.getResponseCode());
  }

  @Test
  public void logHasNoLocationOrIpAddress() throws Exception {
    String query = "lonlats=8.723037,50.000491%7C8.712737,50.002899&profile=trekking&format=geojson";
    assertPrivateLog("/brouter?" + query, "status=200 -> GET /brouter");
    assertPrivateLog("/?" + query, "status=200 -> GET /");
    // parameters are also accepted within the path
    assertPrivateLog("/brouter&" + query, "status=200 -> GET (other path)");
    assertPrivateLog("/brouter%3F" + query, "status=200 -> GET (other path)");
    assertPrivateLog("/8.723037,50.000491", "status=404 -> GET (other path)");
    // exception messages quote the value
    assertPrivateLog("/brouter?lonlats=8.723037x,50.000491%7C8.712737,50.002899&profile=trekking", "status=500 -> GET /brouter");
    assertPrivateLog("/brouter?" + query + "&straight=8.723037", "status=200 -> GET /brouter");
    assertPrivateLog("/brouter?" + query.replace("geojson", "8.723037"), "status=200 -> GET /brouter");
    // a point without map data
    assertPrivateLog("/brouter?lonlats=8.723037,20.000491%7C8.712737,20.002899&profile=trekking", "status=400 -> GET /brouter");
  }

  @Test
  public void fullRequestLogCanBeEnabled() throws Exception {
    System.setProperty("logFullRequests", "true");
    try {
      String log = captureLog("/brouter?lonlats=8.723037,50.000491%7C8.712737,50.002899&profile=trekking");
      Assert.assertTrue(log, log.contains("ip=203.0.113.7"));
      Assert.assertTrue(log, log.contains("lonlats=8.723037,50.000491"));
    } finally {
      System.clearProperty("logFullRequests");
    }
  }

  @Test
  public void describeRequestHidesUnknownParts() {
    Assert.assertEquals("(malformed request)", RouteServer.describeRequest(null));
    Assert.assertEquals("(malformed request)", RouteServer.describeRequest("8.723037,50.000491"));
    Assert.assertEquals("(other method) (other path)", RouteServer.describeRequest("8.723037 50.000491 HTTP/1.1"));
    Assert.assertEquals("POST /brouter/profile", RouteServer.describeRequest("POST /brouter/profile/custom_1 HTTP/1.1"));
    Assert.assertEquals("GET /brouter/suspects", RouteServer.describeRequest("GET /brouter/suspects/world/123 HTTP/1.1"));
  }

  private static void assertPrivateLog(String target, String expectedEnd) throws Exception {
    String log = captureLog(target);
    Assert.assertTrue(log, log.contains(expectedEnd + System.lineSeparator()));
    for (String secret : new String[]{"8.72", "8.71", "50.00", "20.00", "lonlats", "203.0.113", "127.0.0", "ip="}) {
      Assert.assertFalse(secret + " found in: " + log, log.contains(secret));
    }
  }

  /**
   * Everything written to stdout and stderr for one request
   */
  private static String captureLog(String target) throws Exception {
    PrintStream originalOut = System.out;
    PrintStream originalErr = System.err;
    ByteArrayOutputStream log = new ByteArrayOutputStream();
    PrintStream capture = new PrintStream(log, true, "UTF-8");
    System.setOut(capture);
    System.setErr(capture);
    try {
      try (Socket socket = new Socket(host, Integer.parseInt(port))) {
        socket.getOutputStream().write(("GET " + target + " HTTP/1.1\r\nHost: localhost\r\n"
          + "X-Forwarded-For: 203.0.113.7\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        socket.getInputStream().readAllBytes();
      }
      // the request is logged after the connection was closed
      for (int i = 0; i < 100 && !log.toString("UTF-8").contains(" -> "); i++) {
        Thread.sleep(50);
      }
      // let the rest of the line arrive
      Thread.sleep(50);
    } finally {
      System.setOut(originalOut);
      System.setErr(originalErr);
    }
    return log.toString("UTF-8");
  }

  private static String buildLargePolygon() {
    StringBuilder polygon = new StringBuilder();
    for (int i = 0; i < 600; i++) {
      double angle = Math.PI * 2. * i / 600.;
      double lon = 8.80 + Math.cos(angle) * 0.01;
      double lat = 50.05 + Math.sin(angle) * 0.01;
      if (i > 0) {
        polygon.append(',');
      }
      polygon.append(lon).append(',').append(lat);
    }
    return polygon.toString();
  }
}

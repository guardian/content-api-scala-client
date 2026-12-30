package com.gu.contentapi.client

import java.io.IOException
import okhttp3.{Interceptor, MediaType, OkHttpClient, Protocol, Response, ResponseBody}
import okio.{Buffer, BufferedSource}
import org.scalatest.flatspec.AnyFlatSpec
import scala.concurrent.Await
import scala.concurrent.ExecutionContext.Implicits.global
import scala.concurrent.duration._

class ResponseBodyFailureTest extends AnyFlatSpec {
  "GuardianContentClient.get" should "fail the future if the response body is truncated" in {
    val client = new GuardianContentClient("unused") {
      override protected val http: OkHttpClient = new OkHttpClient.Builder()
        .addInterceptor(new Interceptor {
          override def intercept(chain: Interceptor.Chain): Response = {
            val truncated = new ResponseBody {
              override def contentType(): MediaType = null
              override def contentLength(): Long = 9L
              override def source(): BufferedSource = new Buffer().writeUtf8("short")
            }
            new Response.Builder()
              .request(chain.request())
              .protocol(Protocol.HTTP_1_1)
              .code(200)
              .message("OK")
              .body(truncated)
              .build()
          }
        })
        .build()
    }
    try {
      val result = client.get("https://example.invalid/test", Map.empty[String, String])
      intercept[IOException] {
        Await.result(result, 2.seconds)
      }
    } finally client.shutdown()
  }
}

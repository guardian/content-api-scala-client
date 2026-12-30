package com.gu.contentapi.client

import java.io.IOException
import java.util.concurrent.TimeUnit

import com.gu.contentapi.client.model.HttpResponse
import okhttp3._

import scala.concurrent.duration.Duration
import scala.concurrent.{ExecutionContext, Future, Promise}
import scala.util.Using

object GuardianContentClient {
  def apply(apiKey: String): GuardianContentClient = {
    implicit val executor = ScheduledExecutor()
    val strategy = BackoffStrategy.doublingStrategy(Duration(250L, TimeUnit.MILLISECONDS), 5)
    GuardianContentClient(apiKey, strategy)
  }

  def apply(apiKey: String, clientBackoffStrategy: BackoffStrategy)(implicit
      executor0: ScheduledExecutor
  ): GuardianContentClient =
    new GuardianContentClient(apiKey) with RetryableContentApiClient {
      override val backoffStrategy: BackoffStrategy = clientBackoffStrategy
      override implicit val executor: ScheduledExecutor = executor0
    }
}

class GuardianContentClient(val apiKey: String) extends ContentApiClient {

  protected def httpClientBuilder = new OkHttpClient.Builder()
    .connectTimeout(1, TimeUnit.SECONDS)
    .readTimeout(2, TimeUnit.SECONDS)
    .followRedirects(true)
    .connectionPool(new ConnectionPool(10, 60, TimeUnit.SECONDS))

  protected val http = httpClientBuilder.build

  def get(url: String, headers: Map[String, String])(implicit
      context: ExecutionContext
  ): Future[HttpResponse] = {

    val reqBuilder = new Request.Builder().url(url)
    val req = headers.foldLeft(reqBuilder) { case (r, (name, value)) =>
      r.header(name, value)
    }

    val promise = Promise[HttpResponse]()

    http.newCall(req.build()).enqueue(new Callback() {
      override def onFailure(call: Call, e: IOException): Unit = promise.failure(e)
      override def onResponse(call: Call, response: Response): Unit = {
        // A body read can fail after OkHttp has already called onResponse.
        // It will not invoke onFailure for that exception.
        promise.complete(Using(response) { r =>
          HttpResponse(r.body().bytes(), r.code(), r.message())
        })
      }
    })

    promise.future
  }

  /** Shutdown the client and clean up all associated resources.
    *
    * Note: behaviour is undefined if you try to use the client after calling this method.
    */
  def shutdown(): Unit = http.dispatcher().executorService().shutdown()

}

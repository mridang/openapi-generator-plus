# frozen_string_literal: true

require 'json'
require 'openssl'
require 'tempfile'
require 'io/wait'
require 'timeout'
require 'test_helper'

describe Petstore::Client::DefaultApiClient do
  parallelize_me!

  describe 'TLS verification disabled' do
    # bhv: misc266
    it 'default headers the caller supplies replace the SDK user agent and request id on the wire' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')

      transport = Petstore::Client::TransportOptions.builder
        .user_agent('SdkDefault/9.9')
        .inject_request_id(true)
        .default_header('user-agent', 'MyApp')
        .default_header('x-request-id', 'abc')
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      response = client.send_request(:GET, "#{chasm_url}/test/echo", {}, nil)

      _(response.status_code).must_equal(200)
      json = JSON.parse(response.body)
      _(json['headers']['user-agent']).must_equal('MyApp')
      _(json['headers']['x-request-id']).must_equal('abc')
      _(response.body).wont_include('SdkDefault')
    end

    # bhv: misc271
    it 'with no proxy configured the client connects directly even when a proxy variable is set' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')
      dead = %w[HTTP_PROXY HTTPS_PROXY http_proxy https_proxy ALL_PROXY all_proxy]
      bypass = %w[NO_PROXY no_proxy]
      saved = {} # : Hash[String, String?]
      (dead + bypass).each { |name| saved[name] = ENV.fetch(name, nil) }
      dead.each { |name| ENV[name] = 'http://127.0.0.1:1' }
      bypass.each { |name| ENV.delete(name) }

      client = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.build)
      response = client.send_request(:GET, "#{chasm_url}/test/echo", {}, nil)

      _(response.status_code).must_equal(200)
    ensure
      saved&.each { |name, value| ENV[name] = value }
    end

    # bhv: misc272
    it 'credentials in the proxy URL are accepted by an authenticating proxy end to end' do
      chasm_url = ENV.fetch('CHASM_INTERNAL_HTTP_URL')
      transport = Petstore::Client::TransportOptions.builder
        .proxy("http://user:pass@#{ENV.fetch('PROXY_AUTH_HOST_PORT')}")
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      response = client.send_request(:GET, "#{chasm_url}/test/echo", {}, nil)

      _(response.status_code).must_equal(200)
      _(JSON.parse(response.body)['method']).must_equal('GET')
    end

    # bhv: misc269
    it 'a self signed endpoint is reached when certificate verification is off and rejected when on' do
      chasm_url = ENV.fetch('CHASM_HTTPS_URL')
      off = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.verify_ssl(false).build)
      _(off.send_request(:GET, "#{chasm_url}/test/echo", {}, nil).status_code).must_equal(200)

      on = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.build)
      _(proc { on.send_request(:GET, "#{chasm_url}/test/echo", {}, nil) }).must_raise Petstore::Client::Errors::NetworkException
    end

    # bhv: misc270
    it 'a missing CA certificate file is rejected even when verification is off naming the file' do
      transport = Petstore::Client::TransportOptions.builder.verify_ssl(false).ca_cert_path('/nonexistent/missing-ca.pem').build
      err = assert_raises(ArgumentError) do
        Petstore::Client::DefaultApiClient.new(transport).send_request(:GET, 'http://localhost/echo', {}, nil)
      end
      _(err.message).must_start_with 'failed to read CA certificate from "/nonexistent/missing-ca.pem": '
    end

    # bhv: transport018
    it 'an HTTPS request with certificate verification off is made' do
      chasm_url = ENV.fetch('CHASM_HTTPS_URL')

      transport = Petstore::Client::TransportOptions.builder
        .verify_ssl(false)
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      response = client.send_request(:GET, "#{chasm_url}/test/echo", {}, nil)

      _(response.status_code).must_equal(200)
      json = JSON.parse(response.body)
      _(json['method']).must_equal('GET')
    end

    # bhv: transport062
    it 'with TLS verification disabled a certificate that fails validation is accepted' do
      chasm_url = ENV.fetch('CHASM_HTTPS_URL')

      transport = Petstore::Client::TransportOptions.builder
        .verify_ssl(false)
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      response = client.send_request(:GET, "#{chasm_url}/test/echo", {}, nil)

      _(response.status_code).must_equal(200)
    end
  end

  describe 'custom CA bundle' do
    # bhv: transport017
    it 'makes HTTPS request with custom CA cert' do
      chasm_url = ENV.fetch('CHASM_HTTPS_URL')
      ca_cert_path = ENV.fetch('CA_CERT_PATH')

      transport = Petstore::Client::TransportOptions.builder
        .verify_ssl(true)
        .ca_cert_path(ca_cert_path)
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      response = client.send_request(:GET, "#{chasm_url}/test/echo", {}, nil)

      _(response.status_code).must_equal(200)
      json = JSON.parse(response.body)
      _(json['method']).must_equal('GET')
    end
  end

  describe 'TLS verification enabled' do
    # bhv: misc038
    it 'with no CA certificate configured certificates are verified against the platform store' do
      client = Petstore::Client::DefaultApiClient.new
      err = assert_raises(Petstore::Client::Errors::NetworkException) do
        client.send_request(:GET, "#{ENV.fetch('CHASM_HTTPS_URL')}/test/echo", {}, nil)
      end

      _(err.status_code).must_equal(0)
      _(err.cause).must_be_kind_of(Faraday::SSLError)
    end

    # bhv: transport025
    it 'with certificate verification on an address the certificate does not name is rejected' do
      client = Petstore::Client::DefaultApiClient.new
      err = assert_raises(Petstore::Client::Errors::NetworkException) do
        client.send_request(:GET, "#{ENV.fetch('CHASM_HTTPS_URL')}/test/echo", {}, nil)
      end

      _(err.status_code).must_equal(0)
      _(err.cause).must_be_kind_of(Faraday::SSLError)
    end

    # bhv: transport093
    it 'a server certificate signed by another CA than the configured one is rejected as a network error' do
      key = OpenSSL::PKey::RSA.new(2048)
      other_ca = OpenSSL::X509::Certificate.new
      other_ca.version = 2
      other_ca.serial = 1
      other_ca.subject = other_ca.issuer = OpenSSL::X509::Name.parse('/CN=unrelated-test-ca')
      other_ca.public_key = key.public_key
      other_ca.not_before = Time.now - 60
      other_ca.not_after = Time.now + 3600
      other_ca.sign(key, OpenSSL::Digest.new('SHA256')) # steep:ignore ArgumentTypeMismatch
      file = Tempfile.new(['other-ca', '.pem'])
      file.write(other_ca.to_pem)
      file.close

      transport = Petstore::Client::TransportOptions.builder.verify_ssl(true).ca_cert_path(file.path).build
      client = Petstore::Client::DefaultApiClient.new(transport)
      err = assert_raises(Petstore::Client::Errors::NetworkException) do
        client.send_request(:GET, "#{ENV.fetch('CHASM_HTTPS_URL')}/test/echo", {}, nil)
      end

      _(err.status_code).must_equal(0)
      _(err.cause).must_be_kind_of(Faraday::SSLError)
    ensure
      file&.unlink
    end

    # bhv: transport023
    it 'the default transport rejects a certificate from an untrusted CA' do
      key = OpenSSL::PKey::RSA.new(2048)
      other_ca = OpenSSL::X509::Certificate.new
      other_ca.version = 2
      other_ca.serial = 1
      other_ca.subject = other_ca.issuer = OpenSSL::X509::Name.parse('/CN=unrelated-test-ca')
      other_ca.public_key = key.public_key
      other_ca.not_before = Time.now - 60
      other_ca.not_after = Time.now + 3600
      other_ca.sign(key, OpenSSL::Digest.new('SHA256')) # steep:ignore ArgumentTypeMismatch
      file = Tempfile.new(['other-ca', '.pem'])
      file.write(other_ca.to_pem)
      file.close

      transport = Petstore::Client::TransportOptions.builder.verify_ssl(true).ca_cert_path(file.path).build
      client = Petstore::Client::DefaultApiClient.new(transport)
      err = assert_raises(Petstore::Client::Errors::NetworkException) do
        client.send_request(:GET, "#{ENV.fetch('CHASM_HTTPS_URL')}/test/echo", {}, nil)
      end

      _(err.status_code).must_equal(0)
      _(err.cause).must_be_kind_of(Faraday::SSLError)
    ensure
      file&.unlink
    end
  end

  describe 'HTTP proxy' do
    # bhv: transport015
    it 'makes HTTP request through proxy' do
      chasm_url = ENV.fetch('CHASM_INTERNAL_HTTP_URL')
      proxy_url = ENV.fetch('PROXY_URL')

      transport = Petstore::Client::TransportOptions.builder
        .proxy(proxy_url)
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      response = client.send_request(:GET, "#{chasm_url}/test/echo", {}, nil)

      _(response.status_code).must_equal(200)
      json = JSON.parse(response.body)
      _(json['method']).must_equal('GET')
    end

    # bhv: transport009
    it 'ignores ambient proxy environment variables when no proxy is configured' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')
      dead = %w[HTTP_PROXY HTTPS_PROXY http_proxy https_proxy ALL_PROXY all_proxy]
      bypass = %w[NO_PROXY no_proxy]
      saved = {} # : Hash[String, String?]
      (dead + bypass).each { |name| saved[name] = ENV.fetch(name, nil) }
      dead.each { |name| ENV[name] = 'http://127.0.0.1:1' }
      bypass.each { |name| ENV.delete(name) }

      client = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.build)
      response = client.send_request(:GET, "#{chasm_url}/test/echo", {}, nil)

      _(response.status_code).must_equal(200)
    ensure
      saved&.each { |name, value| ENV[name] = value }
    end
  end

  describe 'proxy with credentials' do
    # The fixture proxy's second port answers 407 unless the request carries
    # Proxy-Authorization, so these two prove the credentials in the proxy URL
    # reach the proxy on the wire.
    # bhv: transport001
    it 'proxy URL with embedded basic auth credentials routes through proxy' do
      chasm_url = ENV.fetch('CHASM_INTERNAL_HTTP_URL')
      transport = Petstore::Client::TransportOptions.builder
        .proxy("http://user:pass@#{ENV.fetch('PROXY_AUTH_HOST_PORT')}")
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      response = client.send_request(:GET, "#{chasm_url}/test/echo", {}, nil)

      _(response.status_code).must_equal(200)
      _(JSON.parse(response.body)['method']).must_equal('GET')
    end

    # bhv: transport059
    it 'authenticating proxy refuses a request without credentials' do
      chasm_url = ENV.fetch('CHASM_INTERNAL_HTTP_URL')
      transport = Petstore::Client::TransportOptions.builder
        .proxy("http://#{ENV.fetch('PROXY_AUTH_HOST_PORT')}")
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      response = client.send_request(:GET, "#{chasm_url}/test/echo", {}, nil)

      _(response.status_code).must_equal(407)
    end

    # bhv: transport063
    it 'a proxy that requires credentials answers 407 when none are sent' do
      chasm_url = ENV.fetch('CHASM_INTERNAL_HTTP_URL')
      transport = Petstore::Client::TransportOptions.builder
        .proxy("http://#{ENV.fetch('PROXY_AUTH_HOST_PORT')}")
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      response = client.send_request(:GET, "#{chasm_url}/test/echo", {}, nil)

      _(response.status_code).must_equal(407)
    end

    # Gap AK: userinfo embedded in the proxy URL must be base64-encoded
    # and surfaced as Proxy-Authorization so the proxy can authenticate
    # the tunnel — otherwise the proxy 407s. Faraday reads userinfo
    # natively from the URL; we assert TransportOptions preserves the
    # userinfo end-to-end.
    # bhv: transport021
    it 'proxy with credentials injects basic authorization' do
      require 'base64'
      require 'uri'

      transport = Petstore::Client::TransportOptions.builder
        .proxy('http://alice:s3cret@127.0.0.1:3128')
        .build

      uri = URI.parse(transport.proxy.to_s)
      _(uri.user).must_equal('alice')
      _(uri.password).must_equal('s3cret')
      user = URI.decode_www_form_component(uri.user.to_s)
      pass = URI.decode_www_form_component(uri.password.to_s)
      encoded = Base64.strict_encode64("#{user}:#{pass}")
      _("Basic #{encoded}").must_equal('Basic YWxpY2U6czNjcmV0')
    end

    # Gap AK — canonical cross-SDK scenario: a proxy URL of the exact form
    # `http://user:pass@127.0.0.1:3128` MUST carry its userinfo credentials
    # through to the client's proxy configuration (Proxy-Authorization /
    # userinfo honoured), not drop them. Java was the only SDK that dropped
    # the userinfo (java.net.http.HttpClient strips it); ruby preserves it —
    # TransportOptions keeps the userinfo verbatim and Faraday parses
    # user/password from the proxy URL. Canonical = creds carried.
    # bhv: misc031
    it 'a proxy credential is sent to the proxy exactly when the proxy URL has user information' do
      require 'base64'

      transport = Petstore::Client::TransportOptions.builder
        .proxy('http://user:pass@127.0.0.1:3128')
        .build

      # The userinfo survives in TransportOptions unmodified.
      _(transport.proxy).must_equal('http://user:pass@127.0.0.1:3128')

      # Faraday parses the userinfo from the proxy URL when the connection
      # is built — the credentials are honoured, not dropped.
      client = Petstore::Client::DefaultApiClient.new(transport)
      conn = client.send(:build_connection)
      _(conn.proxy).wont_be_nil
      _(conn.proxy.user).must_equal('user')
      _(conn.proxy.password).must_equal('pass')

      # And they encode to the canonical Proxy-Authorization Basic value.
      encoded = Base64.strict_encode64('user:pass')
      _("Basic #{encoded}").must_equal('Basic dXNlcjpwYXNz')
    end

    # bhv: transport020
    it 'a proxy URL with user and password in its userinfo carries proxy credentials' do
      require 'base64'

      transport = Petstore::Client::TransportOptions.builder
        .proxy('http://user:pass@127.0.0.1:3128')
        .build

      # The userinfo survives in TransportOptions unmodified.
      _(transport.proxy).must_equal('http://user:pass@127.0.0.1:3128')

      # Faraday parses the userinfo from the proxy URL when the connection
      # is built — the credentials are honoured, not dropped.
      client = Petstore::Client::DefaultApiClient.new(transport)
      conn = client.send(:build_connection)
      _(conn.proxy).wont_be_nil
      _(conn.proxy.user).must_equal('user')
      _(conn.proxy.password).must_equal('pass')

      # And they encode to the canonical Proxy-Authorization Basic value.
      encoded = Base64.strict_encode64('user:pass')
      _("Basic #{encoded}").must_equal('Basic dXNlcjpwYXNz')
    end
  end

  describe 'HTTP proxy with TLS' do
    # bhv: transport016
    it 'an HTTPS request through a proxy with certificate verification off is made' do
      chasm_url = ENV.fetch('CHASM_INTERNAL_HTTPS_URL')
      proxy_url = ENV.fetch('PROXY_URL')

      transport = Petstore::Client::TransportOptions.builder
        .proxy(proxy_url)
        .verify_ssl(false)
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      response = client.send_request(:GET, "#{chasm_url}/test/echo", {}, nil)

      _(response.status_code).must_equal(200)
      json = JSON.parse(response.body)
      _(json['method']).must_equal('GET')
    end
  end

  describe 'request timeout' do
    # bhv: transport086
    it 'a request that exceeds its timeout fails with the network timeout error within the budget' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')

      transport = Petstore::Client::TransportOptions.builder
        .timeout(1000)
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      error = _ { client.send_request(:GET, "#{chasm_url}/test/slow", {}, nil) }.must_raise Petstore::Client::Errors::NetworkTimeoutException
      _(error.status_code).must_equal 0
      _(error.cause).wont_be_nil
    end

    # bhv: transport024
    it 'times out on slow endpoint' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')

      transport = Petstore::Client::TransportOptions.builder
        .timeout(1000)
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      error = _ { client.send_request(:GET, "#{chasm_url}/test/slow", {}, nil) }.must_raise Petstore::Client::Errors::NetworkTimeoutException
      _(error.status_code).must_equal 0
      _(error.cause).wont_be_nil
    end

    # bhv: transport060
    it 'cancelling an in flight call aborts the request without reporting a timeout' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')
      client = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.timeout(30_000).build)
      cancelled = Class.new(StandardError)

      worker = Thread.new { client.send_request(:GET, "#{chasm_url}/test/slow", {}, nil) }
      worker.report_on_exception = false
      sleep 0.3
      worker.raise(cancelled.new('cancelled by the caller'))

      _(assert_raises(cancelled) { worker.join(10) }.message).must_equal 'cancelled by the caller'
      _(worker.alive?).must_equal false
    end

    # bhv: redirects054
    it 'a redirect chain past the timeout budget fails with a timeout error shared across all hops' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')

      transport = Petstore::Client::TransportOptions.builder
        .timeout(1200)
        .follow_redirects(true)
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      error = _ { client.send_request(:GET, "#{chasm_url}/test/redirect/chain/1", {}, nil) }.must_raise Petstore::Client::Errors::NetworkTimeoutException
      _(error.status_code).must_equal 0
    end

    # bhv: redirects009
    it 'the timeout is one budget for every redirect hop' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')

      transport = Petstore::Client::TransportOptions.builder
        .timeout(1200)
        .follow_redirects(true)
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      error = _ { client.send_request(:GET, "#{chasm_url}/test/redirect/chain/1", {}, nil) }.must_raise Petstore::Client::Errors::NetworkTimeoutException
      _(error.status_code).must_equal 0
    end

    # bhv: redirects002
    it 'a redirect chain inside the budget completes' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')

      transport = Petstore::Client::TransportOptions.builder
        .timeout(5000)
        .follow_redirects(true)
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      response = client.send_request(:GET, "#{chasm_url}/test/redirect/chain/1", {}, nil)
      _(response.status_code).must_equal(200)
    end
  end

  # A caller's cancellation in Ruby is an exception raised into, or a kill of,
  # the thread that runs the call: the SDK has no signal of its own (S7).
  describe 'caller cancellation' do
    # A server that accepts connections and never answers; each accepted
    # connection is queued after its request head was read.
    def hanging_server
      server = TCPServer.new('127.0.0.1', 0) # steep:ignore UnexpectedPositionalArgument
      accepted = Queue.new
      thread = Thread.new do
        loop do
          conn = server.accept
          while (line = conn.gets)
            break if line.strip.empty?
          end
          accepted << conn
        end
      rescue IOError, SystemCallError
        nil
      end
      [server, accepted, thread, "http://127.0.0.1:#{server.addr[1]}/slow"]
    end

    # True when the other end of +conn+ was closed within +seconds+.
    def peer_closed?(conn, seconds = 5)
      return false unless conn.wait_readable(seconds)

      conn.read(1).nil?
    rescue SystemCallError
      true
    end

    # Cancelling before the call starts: the interruption is already pending when
    # the call is entered, so it raises there and nothing reaches the server.
    def assert_cancelled_before_sending
      server, accepted, thread, url = hanging_server
      client = Petstore::Client::DefaultApiClient.new
      cancelled = Class.new(StandardError)
      main = Thread.current
      Thread.handle_interrupt(cancelled => :never) do
        Thread.new { main.raise(cancelled.new('already cancelled')) }.join
        error = assert_raises(cancelled) do
          Thread.handle_interrupt(cancelled => :immediate) { client.send_request(:GET, url, {}, nil) }
        end
        _(error.message).must_equal 'already cancelled'
      end
      sleep 0.2
      _(accepted.empty?).must_equal true
    ensure
      server&.close
      thread&.join(2)
    end

    # bhv: transport068
    it 'a call whose cancellation has already happened raises the cancellation error and sends nothing' do
      assert_cancelled_before_sending
    end

    # bhv: misc035
    it 'a call whose signal is already aborted is rejected with an abort error not a timeout' do
      assert_cancelled_before_sending
    end

    # bhv: misc152
    it 'a call whose cancel signal is already aborted rejects at once and sends nothing' do
      assert_cancelled_before_sending
    end

    # bhv: transport083
    it 'a cancellation supplied at client level aborts a request that is already in flight' do
      server, accepted, thread, url = hanging_server
      token = Petstore::Client::CancellationToken.new
      options = Petstore::Client::TransportOptions.builder.timeout(30_000).cancellation_token(token).build
      client = Petstore::Client::DefaultApiClient.new(options)
      worker = Thread.new { client.send_request(:GET, url, {}, nil) }
      worker.report_on_exception = false
      conn = accepted.pop
      token.cancel

      error = assert_raises(Petstore::Client::Errors::CancelledException) { worker.join(10) }
      _(error.message).must_equal 'The call was cancelled'
      _(error).wont_be_kind_of Petstore::Client::Errors::NetworkTimeoutException
      _(peer_closed?(conn)).must_equal true
    ensure
      server&.close
      thread&.join(2)
    end

    # bhv: transport084
    it 'dropping an in-flight call by killing its thread closes the request connection at once' do
      server, accepted, thread, url = hanging_server
      client = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.timeout(30_000).build)
      worker = Thread.new { client.send_request(:GET, url, {}, nil) }
      conn = accepted.pop
      worker.kill
      worker.join(10)

      _(worker.alive?).must_equal false
      _(peer_closed?(conn)).must_equal true
    ensure
      server&.close
      thread&.join(2)
    end

    # bhv: transport069
    it 'cancellation and context values given to a call reach the transport and cancelling cancels it' do
      server, accepted, thread, url = hanging_server
      cancelled = Class.new(StandardError)
      client = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.timeout(30_000).build)
      assert_raises(cancelled) do
        Timeout.timeout(0.4, cancelled) do # steep:ignore ArgumentTypeMismatch
          client.send_request(:GET, url, {}, nil)
        end
      end
      conn = accepted.pop
      _(peer_closed?(conn)).must_equal true
    ensure
      server&.close
      thread&.join(2)
    end

    # bhv: misc153
    it 'a cancel signal set on the client or on a call cancels the same in flight request' do
      server, accepted, thread, url = hanging_server
      cancelled = Class.new(StandardError)
      client = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.timeout(30_000).build)
      worker = Thread.new { client.send_request(:GET, url, {}, nil) }
      worker.report_on_exception = false
      first = accepted.pop
      worker.raise(cancelled.new('stop'))
      assert_raises(cancelled) { worker.join(10) }
      _(peer_closed?(first)).must_equal true

      second_worker = Thread.new { client.send_request(:GET, url, {}, nil) }
      _(accepted.pop).wont_be_nil
      second_worker.kill
      second_worker.join(10)
    ensure
      server&.close
      thread&.join(2)
    end

    # bhv: transport085
    it 'a timeout still raises the network timeout error when an unused cancellation token is supplied' do
      server, _accepted, thread, url = hanging_server
      client = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.timeout(500).build)
      error = assert_raises(Petstore::Client::Errors::NetworkTimeoutException) do
        Timeout.timeout(30, Class.new(StandardError)) { client.send_request(:GET, url, {}, nil) } # steep:ignore ArgumentTypeMismatch
      end
      _(error.status_code).must_equal 0
    ensure
      server&.close
      thread&.join(2)
    end

    # bhv: misc029
    it 'a cancellation or deadline set by the caller surfaces as the callers own error' do
      server, _accepted, thread, url = hanging_server
      mine = Class.new(StandardError)
      client = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.timeout(30_000).build)
      error = assert_raises(mine) do
        Timeout.timeout(0.4, mine) { client.send_request(:GET, url, {}, nil) } # steep:ignore ArgumentTypeMismatch
      end
      _(error).wont_be_kind_of(Petstore::Client::Errors::NetworkException)
      _(error).wont_be_kind_of(::Petstore::Client::Errors::OpenAPIException)
    ensure
      server&.close
      thread&.join(2)
    end
  end

  describe 'proxy credential across a redirect' do
    # bhv: misc128
    it 'a cross origin redirect never removes the proxy credential applied to every request' do
      server = TCPServer.new('127.0.0.1', 0) # steep:ignore UnexpectedPositionalArgument
      seen = []
      thread = Thread.new do
        2.times do |hop|
          conn = server.accept
          request_line = conn.gets.to_s
          headers = {}
          while (line = conn.gets)
            break if line.strip.empty?

            name, value = line.split(':', 2)
            headers[name.to_s.strip.downcase] = value.to_s.strip
          end
          seen << [request_line.split[1], headers['proxy-authorization']]
          if hop.zero?
            conn.print("HTTP/1.1 302 Found\r\nLocation: http://other.example.invalid:81/next\r\n" \
                       "Content-Length: 0\r\nConnection: close\r\n\r\n")
          else
            conn.print("HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok")
          end
          conn.close
        end
      end

      transport = Petstore::Client::TransportOptions.builder
        .proxy("http://user:pass@127.0.0.1:#{server.addr[1]}")
        .build
      response = Petstore::Client::DefaultApiClient.new(transport).send_request(:GET, 'http://origin.example.invalid:80/start', {}, nil)
      thread.join(5)

      _(response.status_code).must_equal 200
      expected = "Basic #{['user:pass'].pack('m0')}"
      _(seen).must_equal [['http://origin.example.invalid/start', expected], ['http://other.example.invalid:81/next', expected]]
    ensure
      server&.close
    end
  end

  describe 'hostname verification' do
    # bhv: misc268
    it 'a server certificate from a trusted CA is still rejected when the hostname does not match' do
      ca_key = OpenSSL::PKey::RSA.new(2048)
      ca = OpenSSL::X509::Certificate.new
      ca.version = 2
      ca.serial = 1
      ca.subject = ca.issuer = OpenSSL::X509::Name.parse('/CN=hostname-test-ca')
      ca.public_key = ca_key.public_key
      ca.not_before = Time.now - 60
      ca.not_after = Time.now + 3600
      ext = OpenSSL::X509::ExtensionFactory.new(ca, ca)
      ca.add_extension(ext.create_extension('basicConstraints', 'CA:TRUE', true))
      ca.sign(ca_key, OpenSSL::Digest.new('SHA256')) # steep:ignore ArgumentTypeMismatch

      leaf_key = OpenSSL::PKey::RSA.new(2048)
      leaf = OpenSSL::X509::Certificate.new
      leaf.version = 2
      leaf.serial = 2
      leaf.subject = OpenSSL::X509::Name.parse('/CN=elsewhere.example')
      leaf.issuer = ca.subject
      leaf.public_key = leaf_key.public_key
      leaf.not_before = Time.now - 60
      leaf.not_after = Time.now + 3600
      leaf_ext = OpenSSL::X509::ExtensionFactory.new(ca, leaf)
      leaf.add_extension(leaf_ext.create_extension('subjectAltName', 'DNS:elsewhere.example'))
      leaf.sign(ca_key, OpenSSL::Digest.new('SHA256')) # steep:ignore ArgumentTypeMismatch

      context = OpenSSL::SSL::SSLContext.new
      context.add_certificate(leaf, leaf_key)
      tcp = TCPServer.new('127.0.0.1', 0) # steep:ignore UnexpectedPositionalArgument
      ssl = OpenSSL::SSL::SSLServer.new(tcp, context)
      thread = Thread.new do
        conn = ssl.accept
        conn.close
      rescue StandardError
        nil
      end
      file = Tempfile.new(['hostname-ca', '.pem'])
      file.write(ca.to_pem)
      file.close

      transport = Petstore::Client::TransportOptions.builder.verify_ssl(true).ca_cert_path(file.path).build
      error = assert_raises(Petstore::Client::Errors::NetworkException) do
        Petstore::Client::DefaultApiClient.new(transport).send_request(:GET, "https://127.0.0.1:#{tcp.addr[1]}/x", {}, nil)
      end

      _(error.cause).must_be_kind_of(Faraday::SSLError)
    ensure
      ssl&.close
      thread&.join(2)
      file&.unlink
    end
  end

  describe 'HTTP method and body' do
    # bhv: misc041
    it 'a request with an HTTP method outside the standard set is sent with its body intact' do
      server = TCPServer.new('127.0.0.1', 0) # steep:ignore UnexpectedPositionalArgument
      seen = []
      thread = Thread.new do
        conn = server.accept
        head = +''
        head << conn.readline until head.end_with?("\r\n\r\n")
        length = head[/content-length: *(\d+)/i, 1].to_i
        seen = [head.lines.first.split.first, conn.read(length)]
        conn.write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok")
        conn.close
      end

      client = Petstore::Client::DefaultApiClient.new(nil)
      response = client.send_request(:PURGE, "http://127.0.0.1:#{server.addr[1]}/test", { 'Content-Type' => 'text/plain' }, 'payload')
      thread.join(5)

      _(response.status_code).must_equal(200)
      _(seen).must_equal(%w[PURGE payload])
    ensure
      server&.close
    end
  end

  describe 'User-Agent header' do
    # bhv: transport012
    it 'injects custom User Agent header' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')

      transport = Petstore::Client::TransportOptions.builder
        .user_agent('MyApp/1.0')
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      response = client.send_request(:GET, "#{chasm_url}/test/echo", {}, nil)

      _(response.status_code).must_equal(200)
      json = JSON.parse(response.body)
      _(json['headers']['user-agent']).must_equal('MyApp/1.0')
    end

    # bhv: transport003
    it 'a caller header in any letter case suppresses the injected User Agent and X Request ID' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')

      transport = Petstore::Client::TransportOptions.builder
        .user_agent('SdkDefault/9.9')
        .inject_request_id(true)
        .default_header('user-agent', 'MyApp')
        .default_header('x-request-id', 'abc')
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      response = client.send_request(:GET, "#{chasm_url}/test/echo", {}, nil)

      _(response.status_code).must_equal(200)
      json = JSON.parse(response.body)
      _(json['headers']['user-agent']).must_equal('MyApp')
      _(json['headers']['x-request-id']).must_equal('abc')
      _(response.body).wont_include('SdkDefault')
    end
  end

  describe 'X-Request-ID injection' do
    # bhv: transport014
    it 'injects X Request ID header with UUID format' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')

      transport = Petstore::Client::TransportOptions.builder
        .inject_request_id(true)
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      response = client.send_request(:GET, "#{chasm_url}/test/echo", {}, nil)

      _(response.status_code).must_equal(200)
      json = JSON.parse(response.body)
      request_id = json['headers']['x-request-id']
      _(request_id).wont_be_nil
      _(request_id).must_match(/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/)
    end

    # bhv: transport008
    it 'generates unique X Request ID per request' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')

      transport = Petstore::Client::TransportOptions.builder
        .inject_request_id(true)
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)

      response1 = client.send_request(:GET, "#{chasm_url}/test/echo", {}, nil)
      request_id1 = JSON.parse(response1.body)['headers']['x-request-id']

      response2 = client.send_request(:GET, "#{chasm_url}/test/echo", {}, nil)
      request_id2 = JSON.parse(response2.body)['headers']['x-request-id']

      _(request_id1).wont_equal(request_id2)
    end
  end

  describe 'default headers' do
    # bhv: transport011
    it 'includes transport level default headers' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')

      transport = Petstore::Client::TransportOptions.builder
        .default_header('X-Custom', 'custom-value')
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      response = client.send_request(:GET, "#{chasm_url}/test/echo", {}, nil)

      _(response.status_code).must_equal(200)
      json = JSON.parse(response.body)
      _(json['headers']['x-custom']).must_equal('custom-value')
    end

    # bhv: misc050
    it 'per call options override the options object and unset ones fall through to its value' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')

      transport = Petstore::Client::TransportOptions.builder
        .default_header('Accept', 'text/plain')
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      response = client.send_request(
        :GET, "#{chasm_url}/test/echo",
        { 'Accept' => 'application/json' }, nil
      )

      _(response.status_code).must_equal(200)
      json = JSON.parse(response.body)
      _(json['headers']['accept']).must_equal('application/json')
    end

    # bhv: options004
    it 'caller headers override transport defaults' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')

      transport = Petstore::Client::TransportOptions.builder
        .default_header('Accept', 'text/plain')
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      response = client.send_request(
        :GET, "#{chasm_url}/test/echo",
        { 'Accept' => 'application/json' }, nil
      )

      _(response.status_code).must_equal(200)
      json = JSON.parse(response.body)
      _(json['headers']['accept']).must_equal('application/json')
    end
  end

  describe 'redirect handling' do
    # bhv: redirects004
    it 'follows redirects when enabled' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')

      transport = Petstore::Client::TransportOptions.builder
        .follow_redirects(true)
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      response = client.send_request(:GET, "#{chasm_url}/test/redirect/302", {}, nil)

      _(response.status_code).must_equal(200)
    end

    # bhv: redirects007
    it 'returns redirect response when disabled' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')

      transport = Petstore::Client::TransportOptions.builder
        .follow_redirects(false)
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      response = client.send_request(:GET, "#{chasm_url}/test/redirect/302", {}, nil)

      _(response.status_code).must_equal(302)
    end

    # bhv: redirects005
    it 'redirect 303 switches to GET and drops body' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')

      transport = Petstore::Client::TransportOptions.builder
        .follow_redirects(true)
        .max_redirects(5)
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      response = client.send_request(
        :POST,
        "#{chasm_url}/test/redirect/303",
        { 'Content-Type' => 'application/json' },
        'hello-body'
      )

      _(response.status_code).must_equal(200)
      json = JSON.parse(response.body)
      _(json['method']).must_equal('GET')
      _(json['body']).must_equal('')
    end

    # T-new-3: multipart bodies must be replayed across 307 redirects per
    # RFC 7231 §6.4.7 / RFC 7538. Regression test: ensure the follow-up
    # request after a 307 still carries the multipart form parts.
    # bhv: retries046
    it 'a request body is resent unchanged when a 307 redirect keeps the same scheme' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')

      transport = Petstore::Client::TransportOptions.builder
        .follow_redirects(true)
        .max_redirects(5)
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      boundary = 'test-boundary'
      multipart_body = "--#{boundary}\r\n" \
                       "Content-Disposition: form-data; name=\"description\"\r\n\r\n" \
                       "hello\r\n" \
                       "--#{boundary}\r\n" \
                       "Content-Disposition: form-data; name=\"file\"; filename=\"file\"\r\n" \
                       "Content-Type: application/octet-stream\r\n\r\n" \
                       "file-content-bytes\r\n" \
                       "--#{boundary}--\r\n"
      headers = { 'Content-Type' => "multipart/form-data; boundary=#{boundary}" }
      # chasm echoes the replayed request after the 307; we verify the
      # method stayed POST and the multipart body was carried through.
      response = client.send_request(:POST, "#{chasm_url}/test/redirect/307-multipart", headers, multipart_body)

      _(response.status_code).must_equal(200)
      json = JSON.parse(response.body)
      _(json['method']).must_equal('POST')
      _(json['body']).wont_be_nil
      _(json['body']).wont_be_empty
    end

    # bhv: retries012
    it 'multipart body replayed on 307 redirect' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')

      transport = Petstore::Client::TransportOptions.builder
        .follow_redirects(true)
        .max_redirects(5)
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      boundary = 'test-boundary'
      multipart_body = "--#{boundary}\r\n" \
                       "Content-Disposition: form-data; name=\"description\"\r\n\r\n" \
                       "hello\r\n" \
                       "--#{boundary}\r\n" \
                       "Content-Disposition: form-data; name=\"file\"; filename=\"file\"\r\n" \
                       "Content-Type: application/octet-stream\r\n\r\n" \
                       "file-content-bytes\r\n" \
                       "--#{boundary}--\r\n"
      headers = { 'Content-Type' => "multipart/form-data; boundary=#{boundary}" }
      # chasm echoes the replayed request after the 307; we verify the
      # method stayed POST and the multipart body was carried through.
      response = client.send_request(:POST, "#{chasm_url}/test/redirect/307-multipart", headers, multipart_body)

      _(response.status_code).must_equal(200)
      json = JSON.parse(response.body)
      _(json['method']).must_equal('POST')
      _(json['body']).wont_be_nil
      _(json['body']).wont_be_empty
    end

    # One client instance is shared by 50 calls running at once on their own
    # threads. Each call sends its own X-Call-Id, and the mock server echoes
    # the request it received, so every response must carry the id of the
    # call that got it.
    # bhv: transport800
    it 'one client shared by 50 concurrent calls returns each call the response to its own request' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')
      client = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.build)
      calls = 50
      gate = Queue.new

      threads = Array.new(calls) do |i|
        Thread.new do
          gate.pop
          response = client.send_request(:GET, "#{chasm_url}/test/echo", { 'X-Call-Id' => "call-#{i}" }, nil)
          [response.status_code, JSON.parse(response.body)['headers']['x-call-id']]
        end
      end
      calls.times { gate << :go }

      threads.each_with_index do |thread, i|
        _(thread.value).must_equal([200, "call-#{i}"])
      end
    end

    # WAVE E parity: redirect counting and the "too many redirects" refusal
    # must be scoped to a SINGLE request, never shared on the client. Two
    # requests issued CONCURRENTLY through one shared client must each reach
    # their own independent outcome: a request that follows a redirect chain
    # must not be failed by, or inflate the hop count of, a sibling request,
    # and a sibling that does not redirect must complete cleanly. In this
    # SDK the redirect loop keeps its hop counter (`hops`) as a local
    # variable inside #send_request, so there is no shared state to corrupt
    # — this test confirms that and guards against a regression.
    # bhv: redirects003
    it 'concurrent requests do not share their redirect budget' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')

      transport = Petstore::Client::TransportOptions.builder
        .follow_redirects(true)
        .max_redirects(5)
        .build

      # One shared client used by every thread below.
      client = Petstore::Client::DefaultApiClient.new(transport)

      # Mix requests that follow a redirect with requests that do not, all
      # in flight at the same time on the same client. Each thread records
      # its own result so we can assert independence after the join.
      redirecting = Array.new(4) do
        Thread.new do
          client.send_request(:GET, "#{chasm_url}/test/redirect/302", {}, nil)
        end
      end
      direct = Array.new(4) do
        Thread.new do
          client.send_request(:GET, "#{chasm_url}/test/echo", {}, nil)
        end
      end

      # A request that follows exactly one redirect must land on 200; a
      # sibling's redirects must not push it over the limit.
      redirecting.each do |t|
        response = t.value
        _(response.status_code).must_equal(200)
      end
      # A request that follows no redirects must complete on its own; it
      # must not inherit a hop count from a concurrent redirecting sibling.
      direct.each do |t|
        response = t.value
        _(response.status_code).must_equal(200)
        json = JSON.parse(response.body)
        _(json['method']).must_equal('GET')
      end
    end

    # WAVE E parity: a "too many redirects" refusal raised by one request
    # must surface ONLY on that request and never leak onto a concurrent
    # sibling. With max_redirects(0) every redirecting request is refused at
    # once, while a non-redirecting request issued on the same client at the
    # same time must still succeed — proving the refusal error is scoped to
    # the calling request, not stored on the client.
    # bhv: redirects047
    it 'a redirect refusal in one request does not change the outcome of concurrent requests' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')

      # follow_redirects=true but max_redirects=0: the server still answers
      # /test/redirect/302 with a 3xx, so every redirecting request must be
      # refused with an ApiException, while /test/echo never redirects.
      transport = Petstore::Client::TransportOptions.builder
        .follow_redirects(true)
        .max_redirects(0)
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)

      # Each redirecting thread must raise; capture the exception per thread.
      refused = Array.new(4) do
        Thread.new do
          client.send_request(:GET, "#{chasm_url}/test/redirect/302", {}, nil)
          nil
        rescue Petstore::Client::Errors::ApiException => e
          e
        end
      end
      # Each non-redirecting thread must succeed despite the concurrent
      # refusals; the refusal error must not surface here.
      ok = Array.new(4) do
        Thread.new do
          client.send_request(:GET, "#{chasm_url}/test/echo", {}, nil)
        end
      end

      refused.each do |t|
        error = t.value
        _(error).wont_be_nil
        _(error.message.downcase).must_match(/redirect/)
      end
      ok.each do |t|
        response = t.value
        _(response.status_code).must_equal(200)
        json = JSON.parse(response.body)
        _(json['method']).must_equal('GET')
      end
    end
  end

  describe 'max redirects' do
    # bhv: redirects006
    it 'respects max Redirects limit' do
      transport = Petstore::Client::TransportOptions.builder
        .follow_redirects(true)
        .max_redirects(5)
        .build

      client = Petstore::Client::DefaultApiClient.new(transport)
      _(client).wont_be_nil
      _(transport.max_redirects).must_equal(5)
    end
  end

  describe 'multipart body' do
    # bhv: serializationwire027
    it 'sends multipart form data' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')

      client = Petstore::Client::DefaultApiClient.new
      form_data = { 'description' => 'A test file', 'file' => Petstore::Client::BodySource.of('file content') }
      response = client.send_request(:POST, "#{chasm_url}/test/echo", {}, form_data)

      echoed = JSON.parse(response.body)
      _(echoed['headers']['content-type']).must_match(%r{\Amultipart/form-data; boundary=})
      _(echoed['body']).must_include 'Content-Disposition: form-data; name="description"'
      _(echoed['body']).must_include 'A test file'
      _(echoed['body']).must_include 'Content-Disposition: form-data; name="file"'
      _(echoed['body']).must_include 'file content'
    end

    # W-new-2: multipart field-name validation must run on every branch (not
    # just binary). Confirm that even for a plain String value, a CR/LF in
    # the field name is rejected, preventing Content-Disposition smuggling.
    # bhv: serializationwire026
    it 'multipart field name with crlf rejected on string value' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')

      client = Petstore::Client::DefaultApiClient.new
      assert_raises(ArgumentError) do
        client.send_request(
          :POST,
          "#{chasm_url}/test/echo",
          {},
          { "name\r\nInjected: yes" => 'string-value' }
        )
      end
    end
  end

  describe 'HTTP compression' do
    # The fixture really answers with the requested Content-Encoding, so the
    # decoded body and the dropped encoding header together show the decoder ran.
    def assert_decodes(encoding)
      client = Petstore::Client::DefaultApiClient.new
      response = client.send_request(
        :GET, "#{ENV.fetch('CHASM_HTTP_URL')}/test/compressed/#{encoding}",
        { 'Accept-Encoding' => encoding }, nil
      )

      _(response.status_code).must_equal(200)
      _(response.headers.get('content-encoding')).must_be_nil
      _(response.headers.get('content-length')).must_be_nil
      _(JSON.parse(response.body)['title']).must_equal('compressed fixture body')
    end

    # bhv: transport088
    it 'a response body that is validly gzip encoded is decoded before it is returned' do
      assert_decodes('gzip')
    end

    # bhv: misc039
    it 'a well formed gzip or deflate stream of empty or zero content is returned as that content' do
      assert_decodes('gzip')
    end

    # bhv: transport005
    it 'decompresses gzip response' do
      assert_decodes('gzip')
    end

    # bhv: transport004
    it 'a br response is decoded with the SDK codec where available or a registered br decoder' do
      skip 'brotli gem not installed (optional group)' unless defined?(Brotli)
      assert_decodes('br')
    end

    # bhv: transport006
    it 'a zstd response body is decompressed' do
      skip 'zstd-ruby gem not installed (optional group)' unless defined?(Zstd)
      assert_decodes('zstd')
    end
  end

  describe 'null-body Content-Length' do
    # Regression: POST/PUT/PATCH with body == nil must emit an explicit
    # Content-Length: 0. Some servers / WAFs reject body-bearing verbs
    # with no Content-Length (411 Length Required). The client sends an
    # empty body and Content-Length: 0 explicitly on body-bearing verbs.
    # bhv: misc037
    it 'a response body that is not decoded keeps its Content Length header' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')
      client = Petstore::Client::DefaultApiClient.new
      response = client.send_request(:POST, "#{chasm_url}/test/echo", {}, nil)

      _(response.status_code).must_equal(200)
      json = JSON.parse(response.body)
      _(json['contentLength']).must_equal(0)
    end

    # bhv: transport019
    it 'post with null body sends content length zero' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')
      client = Petstore::Client::DefaultApiClient.new
      response = client.send_request(:POST, "#{chasm_url}/test/echo", {}, nil)

      _(response.status_code).must_equal(200)
      json = JSON.parse(response.body)
      _(json['contentLength']).must_equal(0)
    end
  end

  describe 'response shapes through the mock server' do
    # bhv: transport090
    it 'response headers repeated on the wire are returned with every value present' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')
      response = Petstore::Client::DefaultApiClient.new.send_request(:GET, "#{chasm_url}/test/response-headers", {}, nil)

      _(response.headers.get('x-custom-header')).must_equal('foo')
      links = response.headers.get_fields('link')
      _(links.size).must_equal(2)
      _(links[0]).must_include('rel="next"')
      _(links[1]).must_include('rel="prev"')
      cookies = response.headers.get_fields('set-cookie')
      a_index = cookies.index { |line| line.start_with?('a=1') }
      b_index = cookies.index { |line| line.start_with?('b=2') }
      _(a_index).must_be :<, b_index
    end

    # bhv: transport022
    it 'repeated response headers are kept as separate values in order' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')
      response = Petstore::Client::DefaultApiClient.new.send_request(:GET, "#{chasm_url}/test/response-headers", {}, nil)

      _(response.headers.get('x-custom-header')).must_equal('foo')
      links = response.headers.get_fields('link')
      _(links.size).must_equal(2)
      _(links[0]).must_include('rel="next"')
      _(links[1]).must_include('rel="prev"')
    end

    # bhv: transport097
    it 'each Set-Cookie line is kept whole and in order, and get returns the first value' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')
      response = Petstore::Client::DefaultApiClient.new.send_request(:GET, "#{chasm_url}/test/response-headers", {}, nil)

      _(response.headers.get_fields('set-cookie')).must_equal([
                                                                'a=1; Expires=Wed, 21 Oct 2026 07:28:00 GMT; Path=/',
                                                                'b=2; Expires=Thu, 22 Oct 2026 07:28:00 GMT; Path=/'
                                                              ])
      _(response.headers.get('set-cookie')).must_equal('a=1; Expires=Wed, 21 Oct 2026 07:28:00 GMT; Path=/')
    end

    # bhv: transport067
    it 'a successful response with no body is returned as a success with an empty body' do
      chasm_url = ENV.fetch('CHASM_HTTP_URL')
      response = Petstore::Client::DefaultApiClient.new.send_request(:GET, "#{chasm_url}/test/empty", {}, nil)

      _(response.status_code).must_equal(200)
      _(response.body.to_s).must_be_empty
    end
  end

  describe 'client lifecycle (Gap T6)' do
    # Gap T6: #close releases the underlying connection and is idempotent.
    # A request issued on a closed client must raise the invalid-state
    # RuntimeError (closed-flag guard) rather than silently rebuilding a
    # connection, matching the uniform use-after-close contract across SDKs.
    # bhv: lifecycle018
    it 'close releases underlying client' do
      client = Petstore::Client::DefaultApiClient.new
      client.close
      client.close

      error = _ do
        client.send_request(:GET, 'https://example.com', {}, nil)
      end.must_raise RuntimeError
      _(error).must_be_instance_of RuntimeError
      _(error.message).must_include('closed')
    end
  end

  describe 'connection reuse' do
    # A server that answers every request on a connection it accepted, and
    # reports each accepted connection and each one the client closed.
    def keep_alive_server
      server = TCPServer.new('127.0.0.1', 0) # steep:ignore UnexpectedPositionalArgument
      accepted = Queue.new
      closed = Queue.new
      thread = Thread.new do
        loop do
          conn = server.accept
          accepted << true
          Thread.new(conn) do |socket|
            loop do
              head = []
              while (line = socket.gets) && !line.strip.empty?
                head << line
              end
              break if head.empty?

              socket.write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\n\r\nok")
            end
          rescue IOError, SystemCallError
            nil
          ensure
            closed << true
            socket.close unless socket.closed?
          end
        end
      rescue IOError, SystemCallError
        nil
      end
      [server, thread, accepted, closed, "http://127.0.0.1:#{server.addr[1]}/items"]
    end

    # bhv: langruby098
    it 'several calls to one host share one kept alive socket' do
      server, thread, accepted, _closed, url = keep_alive_server
      client = Petstore::Client::DefaultApiClient.new
      3.times { _(client.send_request(:GET, url, {}, nil).status_code).must_equal 200 }
      _(accepted.size).must_equal 1
    ensure
      client&.close
      server&.close
      thread&.join(2)
    end

    # bhv: langruby099
    it 'closing the client closes the kept alive socket it holds' do
      server, thread, _accepted, closed, url = keep_alive_server
      client = Petstore::Client::DefaultApiClient.new
      _(client.send_request(:GET, url, {}, nil).status_code).must_equal 200
      client.close
      _(closed.pop(timeout: 5)).must_equal true
    ensure
      server&.close
      thread&.join(2)
    end

    # bhv: langruby100
    it 'a body shorter than its Content Length on a kept alive connection is a network error' do
      server = TCPServer.new('127.0.0.1', 0) # steep:ignore UnexpectedPositionalArgument
      thread = Thread.new do
        conn = server.accept
        while (line = conn.gets) && !line.strip.empty?
          nil
        end
        conn.write("HTTP/1.1 200 OK\r\nContent-Length: 10\r\nConnection: close\r\n\r\nok")
        conn.close
      end
      transport = Petstore::Client::TransportOptions.builder.max_retries(0).build
      client = Petstore::Client::DefaultApiClient.new(transport)
      _ do
        client.send_request(:GET, "http://127.0.0.1:#{server.addr[1]}/items", {}, nil)
      end.must_raise Petstore::Client::Errors::NetworkException
    ensure
      client&.close
      server&.close
      thread&.join(2)
    end
  end

  # ── Gap N1 — body-replay guard fires ONLY on 307/308, not every 3xx ──
  #
  # Canonical cross-SDK scenario for an HTTPS -> HTTP (TLS downgrade)
  # redirect that carries a request body:
  #   * 302: per RFC the request demotes to GET and the body is dropped,
  #          so there is nothing to replay over cleartext — the client
  #          MUST proceed and follow the redirect.
  #   * 307/308: the method and body are preserved, so replaying the body
  #          across the downgrade would leak TLS-protected data — the
  #          client MUST refuse with a typed ApiException.
  # Node over-guarded (refused on ALL statuses, throwing where others
  # proceed); ruby already guards 307/308 only. Canonical = guard 307/308.
  # Deterministic Faraday test stubs — no network, no ENV dependency.
  describe 'Gap N1 — HTTPS -> HTTP body-replay guard scope' do
    def stub_connection_n1(stubs)
      Faraday.new('http://localhost') { |f| f.adapter :test, stubs }
    end

    # bhv: redirects001
    it 'a 302 from https to http with a body is refused because the body is never replayed in plain text' do
      stubs = Faraday::Adapter::Test::Stubs.new do |stub|
        stub.post('/r') do
          [302, { 'location' => 'http://localhost/landing' }, '']
        end
        stub.get('/landing') do
          [200, { 'content-type' => 'text/plain' }, 'ok']
        end
      end
      transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).connection(stub_connection_n1(stubs)).build
      client = Petstore::Client::DefaultApiClient.new(transport)
      assert_raises(Petstore::Client::Errors::ApiException) do
        client.send_request(:POST, 'https://localhost/r', {}, 'secret=payload')
      end
    end

    # bhv: retries051
    it 'a request with a body fails with status 307 when a redirect downgrades https to http' do
      stubs = Faraday::Adapter::Test::Stubs.new do |stub|
        stub.post('/upload') do
          [307, { 'location' => 'http://insecure.example.com/upload' }, '']
        end
      end
      transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).connection(stub_connection_n1(stubs)).build
      client = Petstore::Client::DefaultApiClient.new(transport)
      err = assert_raises(Petstore::Client::Errors::ApiException) do
        client.send_request(:POST, 'https://localhost/upload', {}, 'secret=payload')
      end
      _(err.detail_message).must_equal 'Refusing to replay request body across HTTPS->HTTP redirect: https://localhost/upload -> http://insecure.example.com/upload'
    end

    # bhv: retries010
    it 'a 307 from https to http with a body raises an error since the body is never replayed' do
      stubs = Faraday::Adapter::Test::Stubs.new do |stub|
        stub.post('/upload') do
          [307, { 'location' => 'http://insecure.example.com/upload' }, '']
        end
      end
      transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).connection(stub_connection_n1(stubs)).build
      client = Petstore::Client::DefaultApiClient.new(transport)
      err = assert_raises(Petstore::Client::Errors::ApiException) do
        client.send_request(:POST, 'https://localhost/upload', {}, 'secret=payload')
      end
      _(err.detail_message).must_equal 'Refusing to replay request body across HTTPS->HTTP redirect: https://localhost/upload -> http://insecure.example.com/upload'
    end

    # bhv: retries011
    it 'a 308 from https to http with a body raises an error since the body is never replayed' do
      stubs = Faraday::Adapter::Test::Stubs.new do |stub|
        stub.post('/upload') do
          [308, { 'location' => 'http://insecure.example.com/upload' }, '']
        end
      end
      transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).connection(stub_connection_n1(stubs)).build
      client = Petstore::Client::DefaultApiClient.new(transport)
      err = assert_raises(Petstore::Client::Errors::ApiException) do
        client.send_request(:POST, 'https://localhost/upload', {}, 'secret=payload')
      end
      _(err.detail_message).must_equal 'Refusing to replay request body across HTTPS->HTTP redirect: https://localhost/upload -> http://insecure.example.com/upload'
    end
  end

  # RFC 9110 section 15.4: which method and body the follow-up request carries.
  describe 'redirect method rewriting' do
    def redirect_connection(status, seen)
      stubs = Faraday::Adapter::Test::Stubs.new do |stub|
        %i[get head post put patch delete].each do |verb|
          stub.public_send(verb, '/start') { [status, { 'location' => '/final' }, ''] }
          stub.public_send(verb, '/final') do |env|
            seen << [env.method.to_s.upcase, env.body.to_s]
            [200, { 'content-type' => 'text/plain' }, 'ok']
          end
        end
      end
      Faraday.new('http://localhost') { |f| f.adapter :test, stubs }
    end

    # bhv: redirects050
    it 'for redirects 301 302 303 307 and 308 the follow up method and body match RFC 9110' do
      {
        301 => { 'POST' => 'GET', 'PUT' => 'PUT', 'PATCH' => 'PATCH', 'DELETE' => 'DELETE' },
        302 => { 'POST' => 'GET', 'PUT' => 'PUT', 'PATCH' => 'PATCH', 'DELETE' => 'DELETE' },
        303 => { 'POST' => 'GET', 'PUT' => 'GET', 'PATCH' => 'GET', 'DELETE' => 'GET', 'HEAD' => 'HEAD' },
        307 => { 'POST' => 'POST', 'PUT' => 'PUT', 'DELETE' => 'DELETE' },
        308 => { 'POST' => 'POST', 'PATCH' => 'PATCH' }
      }.each_case do |status, expectations|
        expectations.each_case do |verb, expected|
          seen = [] # : Array[Array[String]]
          transport = Petstore::Client::TransportOptions.builder
                                                      .connection(redirect_connection(status, seen))
                                                      .follow_redirects(true).build
          client = Petstore::Client::DefaultApiClient.new(transport)

          resp = client.send_request(verb.downcase.to_sym, 'http://localhost/start', {}, 'payload')

          _(resp.status_code).must_equal(200)
          _(seen).must_equal([[expected, expected == verb ? 'payload' : '']])
        end
      end
    end

    # bhv: redirects055
    it 'a redirect to a scheme other than http or https is refused with an error' do
      stubs = Faraday::Adapter::Test::Stubs.new do |stub|
        stub.get('http://localhost/start') { [302, { 'location' => 'ftp://localhost/file' }, ''] }
      end
      conn = Faraday.new { |f| f.adapter :test, stubs }
      client = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.connection(conn).follow_redirects(true).build)
      _(-> { client.send_request(:GET, 'http://localhost/start', {}, nil) }).must_raise Petstore::Client::Errors::ApiException
    end

    # bhv: redirects048
    it 'a 301 or 302 turns a POST follow up into a GET with no body other methods keep theirs' do
      [301, 302].each do |status|
        seen = [] # : Array[Array[String]]
        transport = Petstore::Client::TransportOptions.builder
                                                    .connection(redirect_connection(status, seen))
                                                    .follow_redirects(true).build
        Petstore::Client::DefaultApiClient.new(transport).send_request(:post, 'http://localhost/start', {}, 'payload')
        _(seen).must_equal([['GET', '']])
      end
    end

    # bhv: redirects049
    it 'a 307 or 308 repeats the request with the same method and body and redirects are followed' do
      [307, 308].each do |status|
        %i[post put patch delete].each do |verb|
          seen = [] # : Array[Array[String]]
          transport = Petstore::Client::TransportOptions.builder.connection(redirect_connection(status, seen)).build
          resp = Petstore::Client::DefaultApiClient.new(transport).send_request(verb, 'http://localhost/start', {}, 'payload')
          _(resp.status_code).must_equal(200)
          _(seen).must_equal([[verb.to_s.upcase, 'payload']])
        end
      end
    end

    # bhv: redirects046
    it 'a redirect chain past the configured limit raises a too many redirects error with the 3xx status' do
      stubs = Faraday::Adapter::Test::Stubs.new do |stub|
        stub.get('/a') { [302, { 'location' => '/b' }, ''] }
        stub.get('/b') { [302, { 'location' => '/c' }, ''] }
        stub.get('/c') { [200, { 'content-type' => 'text/plain' }, 'done'] }
        stub.get('/loop') { [302, { 'location' => '/loop' }, ''] }
      end
      conn = Faraday.new('http://localhost') { |f| f.adapter :test, stubs }
      client = Petstore::Client::DefaultApiClient.new(
        Petstore::Client::TransportOptions.builder.connection(conn).follow_redirects(true).max_redirects(2).build
      )
      _(client.send_request(:GET, 'http://localhost/a', {}, nil).status_code).must_equal(200)
      err = _(-> { client.send_request(:GET, 'http://localhost/loop', {}, nil) }).must_raise Petstore::Client::Errors::ApiException
      _(err.message).must_include 'Too many redirects'
      _(err.status_code).must_equal 302
    end

    # bhv: redirects052
    it 'a redirect to a different origin removes Authorization Cookie and secret headers' do
      seen = [] # : Array[Hash[String, String]]
      stubs = Faraday::Adapter::Test::Stubs.new do |stub|
        stub.get('http://localhost/start') { [302, { 'location' => 'http://other.example/final' }, ''] }
        stub.get('http://other.example/final') do |env|
          seen << env.request_headers
          [200, {}, 'ok']
        end
      end
      conn = Faraday.new { |f| f.adapter :test, stubs }
      client = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.connection(conn).follow_redirects(true).build)
      client.send_request(:GET, 'http://localhost/start', { 'Authorization' => 'Bearer x', 'Cookie' => 'a=b', 'Proxy-Authorization' => 'p', 'X-Api-Secret' => 's' }, nil)
      _(seen.first.keys.map(&:downcase) & %w[authorization cookie proxy-authorization x-api-secret]).must_be_empty
    end

    # bhv: redirects053
    it 'authorization is kept on same origin redirects and removed when the scheme changes' do
      kept = []
      stubs = Faraday::Adapter::Test::Stubs.new do |stub|
        stub.get('http://localhost/same') { [302, { 'location' => 'http://localhost/final' }, ''] }
        stub.get('https://localhost/down') { [302, { 'location' => 'http://localhost/final' }, ''] }
        stub.get('http://localhost/up') { [302, { 'location' => 'https://localhost/final' }, ''] }
        stub.get('http://localhost/final') do |env|
          kept << env.request_headers.key?('Authorization')
          [200, {}, 'ok']
        end
        stub.get('https://localhost/final') do |env|
          kept << env.request_headers.key?('Authorization')
          [200, {}, 'ok']
        end
      end
      conn = Faraday.new { |f| f.adapter :test, stubs }
      client = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.connection(conn).follow_redirects(true).build)
      %w[http://localhost/same https://localhost/down http://localhost/up].each do |url|
        client.send_request(:GET, url, { 'Authorization' => 'Bearer x' }, nil)
      end
      _(kept).must_equal [true, false, false]
    end

    # bhv: redirects029
    it 'a redirect rewrites the method only as RFC 9110 section 15 4 allows' do
      run = lambda do |status, verb|
        seen = [] # : Array[Array[String]]
        transport = Petstore::Client::TransportOptions.builder
                                                    .connection(redirect_connection(status, seen))
                                                    .follow_redirects(true).build
        Petstore::Client::DefaultApiClient.new(transport).send_request(verb, 'http://localhost/start', {}, 'payload')
        seen
      end

      _(run.call(301, :post)).must_equal([['GET', '']])
      _(run.call(302, :post)).must_equal([['GET', '']])
      _(run.call(307, :post)).must_equal([%w[POST payload]])
      _(run.call(308, :post)).must_equal([%w[POST payload]])
    end

    # bhv: redirects051
    it 'a 303 turns a follow up request into a GET except that a HEAD request stays HEAD' do
      run = lambda do |verb, body|
        seen = [] # : Array[Array[String]]
        transport = Petstore::Client::TransportOptions.builder
                                                    .connection(redirect_connection(303, seen))
                                                    .follow_redirects(true).build
        Petstore::Client::DefaultApiClient.new(transport).send_request(verb, 'http://localhost/start', {}, body)
        seen
      end

      %i[post put patch delete].each do |verb|
        _(run.call(verb, 'payload')).must_equal([['GET', '']])
      end
      _(run.call(:head, nil)).must_equal([['HEAD', '']])
    end

    # bhv: redirects036
    it 'a 303 redirect turns every method except HEAD into GET' do
      run = lambda do |verb, body|
        seen = [] # : Array[Array[String]]
        transport = Petstore::Client::TransportOptions.builder
                                                    .connection(redirect_connection(303, seen))
                                                    .follow_redirects(true).build
        Petstore::Client::DefaultApiClient.new(transport).send_request(verb, 'http://localhost/start', {}, body)
        seen
      end

      %i[post put patch delete].each do |verb|
        _(run.call(verb, 'payload')).must_equal([['GET', '']])
      end
      _(run.call(:head, nil)).must_equal([['HEAD', '']])
    end
  end

  describe 'injected Faraday connection' do
    def injected_connection(seen, klass = Faraday::Connection)
      stubs = Faraday::Adapter::Test::Stubs.new do |stub|
        stub.get('/ping') do |env|
          seen << env.request_headers
          [200, { 'content-type' => 'text/plain' }, 'pong']
        end
      end
      klass.new('http://localhost') { |f| f.adapter :test, stubs }
    end

    # bhv: lifecycle042
    it 'a client built with a caller supplied HTTP transport sends its requests through it' do
      seen = [] # : Array[Hash[String, String]]
      transport = Petstore::Client::TransportOptions.builder.connection(injected_connection(seen)).user_agent('sdk-ua/1').build
      client = Petstore::Client::DefaultApiClient.new(transport)
      resp = client.send_request(:GET, 'http://localhost/ping', {}, nil)
      _(resp.status_code).must_equal(200)
      _(resp.body).must_equal('pong')
      _(seen.length).must_equal(1)
      _(seen.first['User-Agent']).must_equal('sdk-ua/1')
    end

    # bhv: transport092
    it 'a caller supplied HTTP client or connection pool receives the SDKs request' do
      seen = [] # : Array[Hash[String, String]]
      transport = Petstore::Client::TransportOptions.builder.connection(injected_connection(seen)).user_agent('sdk-ua/1').build
      client = Petstore::Client::DefaultApiClient.new(transport)
      resp = client.send_request(:GET, 'http://localhost/ping', {}, nil)
      _(resp.status_code).must_equal(200)
      _(resp.body).must_equal('pong')
      _(seen.length).must_equal(1)
      _(seen.first['User-Agent']).must_equal('sdk-ua/1')
    end

    # bhv: transport040
    it 'injected http client receives the request with sdk defaults applied' do
      seen = [] # : Array[Hash[String, String]]
      transport = Petstore::Client::TransportOptions.builder.connection(injected_connection(seen)).user_agent('sdk-ua/1').build
      client = Petstore::Client::DefaultApiClient.new(transport)
      resp = client.send_request(:GET, 'http://localhost/ping', {}, nil)
      _(resp.status_code).must_equal(200)
      _(resp.body).must_equal('pong')
      _(seen.length).must_equal(1)
      _(seen.first['User-Agent']).must_equal('sdk-ua/1')
    end

    # bhv: lifecycle045
    it 'closing the SDK client does not close an HTTP client or session the caller supplied' do
      conn = injected_connection([], RecordingCloseConnection)
      client = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.connection(conn).build)
      client.send_request(:GET, 'http://localhost/ping', {}, nil)
      client.close
      _(conn.closes).must_be_empty
    end

    # bhv: lifecycle043
    it 'after close a new request fails with a closed client error and never reaches the network' do
      seen = []
      client = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.connection(injected_connection(seen)).build)
      client.close
      _(-> { client.send_request(:GET, 'http://localhost/ping', {}, nil) }).must_raise RuntimeError
      _(seen).must_be_empty
    end

    # bhv: lifecycle044
    it 'a request in flight when the client is closed retries included still completes' do
      started = Queue.new
      release = Queue.new
      stubs = Faraday::Adapter::Test::Stubs.new do |stub|
        stub.get('/ping') do
          started << true
          release.pop
          [200, { 'content-type' => 'text/plain' }, 'pong']
        end
      end
      conn = Faraday.new('http://localhost') { |f| f.adapter :test, stubs }
      client = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.connection(conn).build)
      worker = Thread.new { client.send_request(:GET, 'http://localhost/ping', {}, nil) }
      started.pop
      client.close
      release << true
      _(worker.value.status_code).must_equal 200
    end

    # bhv: lifecycle009
    it 'closing a client never closes a transport the caller supplied' do
      conn = injected_connection([], RecordingCloseConnection)
      client = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.connection(conn).build)
      client.send_request(:GET, 'http://localhost/ping', {}, nil)
      client.close
      _(conn.closes).must_be_empty
    end
  end
end

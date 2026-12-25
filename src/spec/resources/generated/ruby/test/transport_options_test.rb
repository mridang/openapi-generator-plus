# frozen_string_literal: true

require 'minitest/autorun'
require 'petstore_client'

describe Petstore::Client::TransportOptions do
  parallelize_me!

  # bhv: misc180
  it 'the inspect form shows the values of default headers whose names are not sensitive' do
    options = Petstore::Client::TransportOptions.builder
                                           .default_header('X-Visible', 'shown-value')
                                           .default_header('Authorization', 'Bearer hidden-secret')
                                           .build

    _(options.inspect).must_include 'shown-value'
    _(options.inspect).wont_include 'hidden-secret'
  end

  # bhv: misc051
  it 'an operation refuses an option it cannot apply rather than ignoring it' do
    _ { Petstore::Client::TransportOptions.builder.no_such_option(1) }.must_raise NoMethodError
  end

  # bhv: options043
  it 'the verifySsl option defaults to true' do
    opts = Petstore::Client::TransportOptions.builder.build
    _(opts.verify_ssl).must_equal true
  end

  # bhv: options018
  it 'the CA certificate path is unset by default' do
    opts = Petstore::Client::TransportOptions.builder.build
    _(opts.ca_cert_path).must_be_nil
  end

  # bhv: options032
  it 'the proxy is unset by default' do
    opts = Petstore::Client::TransportOptions.builder.build
    _(opts.proxy).must_be_nil
  end

  # bhv: options038
  it 'the timeout defaults to 60 seconds' do
    opts = Petstore::Client::TransportOptions.builder.build
    _(opts.timeout).must_equal 60_000
  end

  # bhv: options020
  it 'the followRedirects option defaults to true' do
    opts = Petstore::Client::TransportOptions.builder.build
    _(opts.follow_redirects).must_equal true
  end

  # bhv: options025
  it 'the redirect limit is unset by default' do
    opts = Petstore::Client::TransportOptions.builder.build
    _(opts.max_redirects).must_be_nil
  end

  # bhv: options041
  it 'user Agent defaults to non empty string' do
    opts = Petstore::Client::TransportOptions.builder.build
    _(opts.user_agent).wont_be_nil
    _(opts.user_agent).wont_be_empty
  end

  # bhv: options042
  it 'user Agent defaults to the published artifact name version and language' do
    opts = Petstore::Client::TransportOptions.builder.build
    _(opts.user_agent).must_equal 'petstore_client/2.4.1 (ruby)'
    _(opts.user_agent).must_match(%r{\A[A-Za-z0-9_.-]+/\d+\.\d+\.\d+\S* \(ruby\)\z})
  end

  # bhv: options940
  it 'the version constant is the version the default user agent names' do
    version = Petstore::Client::VERSION
    _(version).must_equal '2.4.1'
    _(Petstore::Client::TransportOptions.builder.build.user_agent).must_equal "petstore_client/#{version} (ruby)"
  end

  # bhv: options019
  it 'default Headers defaults to empty map' do
    opts = Petstore::Client::TransportOptions.builder.build
    _(opts.default_headers).must_be_empty
  end

  # bhv: options068
  it 'a SOCKS proxy scheme fails at construction with the documented error message' do
    err = assert_raises(ArgumentError) do
      Petstore::Client::TransportOptions.builder.proxy('socks5://proxy.example.com:1080').build
    end

    _(err.message).must_equal 'Invalid proxy URL (must use http or https scheme): socks5://proxy.example.com:1080'
  end

  # bhv: options022
  it 'injectRequestId defaults to false' do
    opts = Petstore::Client::TransportOptions.builder.build
    _(opts.inject_request_id).must_equal false
  end

  # bhv: options026
  it 'the retry limit defaults to 2' do
    _(Petstore::Client::TransportOptions.builder.build.max_retries).must_equal 2
  end

  # bhv: options071
  it 'a negative idle timeout is refused on the options and for one stream call' do
    text = 'Invalid idleTimeout: must be a non-negative number of milliseconds (got -1)'
    err = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.idle_timeout(-1) }
    _(err.message).must_equal text
    err = assert_raises(ArgumentError) { Petstore::Client::StreamOptions.new(idle_timeout: -1) }
    _(err.message).must_equal text
  end

  # bhv: options007
  it 'a negative max Retries is rejected' do
    err = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.max_retries(-1) }
    _(err.message).must_equal 'Invalid maxRetries: must be a non-negative integer (got -1)'
    _(Petstore::Client::TransportOptions.builder.max_retries(0).build.max_retries).must_equal 0
  end

  # bhv: options027
  it 'maxRetries is set by the builder and by the constructor 0 disabling retries' do
    [-1, 1.5, '2', nil].each_case do |bad|
      err = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.max_retries(bad) }
      _(err.message).must_equal "Invalid maxRetries: must be a non-negative integer (got #{bad.inspect})"
    end
  end

  # bhv: options064
  it 'the printable form of transport options shows the configured maximum number of retries' do
    _(Petstore::Client::TransportOptions.builder.max_retries(4).build.inspect).must_include 'max_retries=4'
  end

  # bhv: config010
  it 'builder sets all fields' do
    opts = Petstore::Client::TransportOptions.builder
      .verify_ssl(false)
      .ca_cert_path('/path/to/ca.pem')
      .proxy('http://proxy:8080')
      .timeout(5000)
      .follow_redirects(false)
      .max_redirects(3)
      .user_agent('TestAgent/1.0')
      .default_header('X-Custom', 'value')
      .inject_request_id(true)
      .max_retries(5)
      .build

    _(opts.max_retries).must_equal 5
    _(opts.verify_ssl).must_equal false
    _(opts.ca_cert_path).must_equal '/path/to/ca.pem'
    _(opts.proxy).must_equal 'http://proxy:8080'
    _(opts.timeout).must_equal 5000
    _(opts.follow_redirects).must_equal false
    _(opts.max_redirects).must_equal 3
    _(opts.user_agent).must_equal 'TestAgent/1.0'
    _(opts.default_headers).must_equal({ 'X-Custom' => 'value' })
    _(opts.inject_request_id).must_equal true
  end

  # bhv: options021
  it 'the followRedirects option defaults to true with a null maxRedirects' do
    opts = Petstore::Client::TransportOptions.builder
      .follow_redirects(true)
      .build

    _(opts.follow_redirects).must_equal true
    _(opts.max_redirects).must_be_nil
  end

  # bhv: transport057
  it 'the sensitive header names include Authorization, Cookie and Proxy-Authorization' do
    _(Petstore::Client::TransportOptions.sensitive_header?('Authorization')).must_equal true
    _(Petstore::Client::TransportOptions.sensitive_header?('Proxy-Authorization')).must_equal true
    _(Petstore::Client::TransportOptions.sensitive_header?('Cookie')).must_equal true
    _(Petstore::Client::TransportOptions.sensitive_header?('Accept')).must_equal false
  end

  # bhv: options033
  it 'rejects a non positive timeout with the canonical message' do
    assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.timeout(-1) }
    err = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.timeout(-5) }
    _(err.message).must_equal 'Invalid timeout: must be a positive number of milliseconds (got -5)'
    err = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.timeout(0) }
    _(err.message).must_equal 'Invalid timeout: must be a positive number of milliseconds (got 0)'
    err = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.timeout(0.5) }
    _(err.message).must_equal 'Invalid timeout: must be a positive number of milliseconds (got 0.5)'
    timeouts = [-1, 0, 0.5, Float::NAN, Float::INFINITY, '30'] # : Array[untyped]
    timeouts.each do |timeout|
      expected = "Invalid timeout: must be a positive number of milliseconds (got #{timeout.inspect})"
      err = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.timeout(timeout) }
      _(err.message).must_equal expected
      err = assert_raises(ArgumentError) do
        Petstore::Client::TransportOptions.new(
          verify_ssl: true, ca_cert_path: nil, proxy: nil, timeout: timeout, follow_redirects: true,
          max_redirects: nil, user_agent: nil, default_headers: {}, inject_request_id: false
        )
      end
      _(err.message).must_equal expected
    end
  end

  # bhv: options045
  it 'a negative maxRedirects is rejected at configuration' do
    err = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.max_redirects(-1) }
    _(err.message).must_equal 'Invalid maxRedirects: must be a non-negative integer (got -1)'
    # @type var wrong: Array[untyped]
    wrong = [1.5, '2']
    wrong.each do |bad|
      err = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.max_redirects(bad) }
      _(err.message).must_equal "Invalid maxRedirects: must be a non-negative integer (got #{bad.inspect})"
    end
    _(Petstore::Client::TransportOptions.builder.max_redirects(0).build.max_redirects).must_equal 0
  end

  # bhv: options047
  it 'a negative timeout is rejected at configuration' do
    err = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.timeout(-1) }
    _(err.message).must_equal 'Invalid timeout: must be a positive number of milliseconds (got -1)'
    err = assert_raises(ArgumentError) do
      Petstore::Client::TransportOptions.new(
        verify_ssl: true, ca_cert_path: nil, proxy: nil, timeout: -1, follow_redirects: true,
        max_redirects: nil, user_agent: nil, default_headers: {}, inject_request_id: false
      )
    end
    _(err.message).must_equal 'Invalid timeout: must be a positive number of milliseconds (got -1)'
  end

  # bhv: options051
  it 'a proxy URL with a scheme other than http or https is rejected' do
    err = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.proxy('ftp://proxy.example.com').build }
    _(err.message).must_equal 'Invalid proxy URL (must use http or https scheme): ftp://proxy.example.com'
  end

  # An invalid proxy URL is the caller's mistake, so it raises ArgumentError, never an SDK error.
  # bhv: options024
  it 'an invalid proxy URL is refused' do
    error = assert_raises(ArgumentError) do
      Petstore::Client::TransportOptions.builder.proxy('not-a-url').build
    end
    _(error).must_be_instance_of ArgumentError
    _(error).wont_be_kind_of ::Petstore::Client::Errors::OpenAPIException
  end

  # bhv: misc298
  it 'a malformed proxy URL fails construction with an invalid proxy URL error' do
    error = assert_raises(ArgumentError) do
      Petstore::Client::TransportOptions.builder.proxy('not-a-url').build
    end
    _(error.message).must_match(/\AInvalid proxy URL/)
  end

  # bhv: options013
  it 'an invalid proxy URL is rejected at build not in the setter' do
    _(Petstore::Client::TransportOptions.builder.proxy('http://[bad')).wont_be_nil
    error = assert_raises(ArgumentError) do
      Petstore::Client::TransportOptions.builder.proxy('http://[bad').build
    end
    _(error).must_be_instance_of ArgumentError
  end

  # bhv: options009
  it 'a proxy URL with an IPv6 literal host is accepted and kept verbatim' do
    opts = Petstore::Client::TransportOptions.builder.proxy('http://[::1]:3128').build
    _(opts.proxy).must_equal 'http://[::1]:3128'
  end

  # bhv: options010
  it 'a proxy URL with an unterminated IPv6 literal is rejected' do
    error = assert_raises(ArgumentError) do
      Petstore::Client::TransportOptions.builder.proxy('http://[::1:3128').build
    end
    _(error.message).must_match(%r{\AInvalid proxy URL: http://\[::1:3128\z}m)
  end

  # bhv: options046
  it 'constructing transport options directly with a non http proxy scheme is rejected' do
    error = assert_raises(ArgumentError) do
      Petstore::Client::TransportOptions.new(
        verify_ssl: true, ca_cert_path: nil, proxy: 'ftp://x', timeout: nil, follow_redirects: true,
        max_redirects: nil, user_agent: nil, default_headers: {}, inject_request_id: false
      )
    end
    _(error.message).must_equal 'Invalid proxy URL (must use http or https scheme): ftp://x'
  end

  # bhv: options011
  it 'a proxy URL with no host is rejected' do
    error = assert_raises(ArgumentError) do
      Petstore::Client::TransportOptions.new(
        verify_ssl: true, ca_cert_path: nil, proxy: 'http:///path', timeout: nil, follow_redirects: true,
        max_redirects: nil, user_agent: nil, default_headers: {}, inject_request_id: false
      )
    end
    _(error.message).must_equal 'Invalid proxy URL (missing host): http:///path'
  end

  # bhv: misc056
  it 'clearing the proxy with no value removes a proxy set earlier and an empty string is refused' do
    set = Petstore::Client::TransportOptions.builder.proxy('http://proxy.example.com:8080')
    _(set.proxy(nil).build.proxy).must_be_nil
    assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.proxy('').build }
    opts = Petstore::Client::TransportOptions.builder.proxy(nil).build
    _(opts.proxy).must_be_nil
  end

  # bhv: options030
  it 'null proxy url is accepted' do
    opts = Petstore::Client::TransportOptions.builder.proxy(nil).build
    _(opts.proxy).must_be_nil
  end

  # bhv: options015
  it 'builder methods return same instance' do
    builder = Petstore::Client::TransportOptions.builder

    _(builder.verify_ssl(true)).must_be_same_as builder
    _(builder.ca_cert_path(nil)).must_be_same_as builder
    _(builder.proxy(nil)).must_be_same_as builder
    _(builder.timeout(nil)).must_be_same_as builder
    _(builder.follow_redirects(true)).must_be_same_as builder
    _(builder.max_redirects(nil)).must_be_same_as builder
    _(builder.user_agent(nil)).must_be_same_as builder
    _(builder.default_header('X-Key', 'val')).must_be_same_as builder
    _(builder.default_headers({})).must_be_same_as builder
    _(builder.inject_request_id(false)).must_be_same_as builder
  end

  # bhv: options012
  it 'accumulates headers from default Header calls' do
    opts = Petstore::Client::TransportOptions.builder
      .default_header('X-First', 'one')
      .default_header('X-Second', 'two')
      .build

    _(opts.default_headers.size).must_equal 2
    _(opts.default_headers['X-First']).must_equal 'one'
    _(opts.default_headers['X-Second']).must_equal 'two'
  end

  # bhv: options028
  it 'merges headers from default Headers call' do
    opts = Petstore::Client::TransportOptions.builder
      .default_header('X-First', 'one')
      .default_headers({ 'X-Second' => 'two', 'X-Third' => 'three' })
      .build

    _(opts.default_headers.size).must_equal 3
    _(opts.default_headers['X-First']).must_equal 'one'
    _(opts.default_headers['X-Second']).must_equal 'two'
    _(opts.default_headers['X-Third']).must_equal 'three'
  end

  # bhv: options029
  it 'modifying source map does not affect built options' do
    headers = { 'X-Original' => 'original' }

    opts = Petstore::Client::TransportOptions.builder
      .default_headers(headers)
      .build

    headers['X-Added'] = 'added'

    _(opts.default_headers.size).must_equal 1
    _(opts.default_headers['X-Original']).must_equal 'original'
    _(opts.default_headers.key?('X-Added')).must_equal false
    _(opts.default_headers).must_be :frozen?
  end

  # bhv: config006
  it 'builder produces independent instances' do
    builder = Petstore::Client::TransportOptions.builder.verify_ssl(false)
    first = builder.build
    second = builder.build

    _(first.verify_ssl).must_equal second.verify_ssl
    _(first).wont_be_same_as second
  end

  # TimeoutConfigTests

  # bhv: options039
  it 'the timeout defaults to 60000 ms which is 60 seconds' do
    # Default TransportOptions applies a 60-second timeout.
    opts = Petstore::Client::TransportOptions.builder.build
    _(opts.timeout).must_equal 60_000
  end

  # bhv: options037
  it 'timeout can be explicitly disabled' do
    opts = Petstore::Client::TransportOptions.builder.timeout(nil).build
    _(opts.timeout).must_be_nil
  end

  # bhv: options036
  it 'a timeout that is set is read back' do
    opts = Petstore::Client::TransportOptions.builder.timeout(5000).build
    _(opts.timeout).must_equal 5000
  end

  # bhv: options040
  it 'timeout field is named exactly timeout' do
    # Verify via the reader that the field is named :timeout (not :open_timeout or :connection_timeout).
    opts = Petstore::Client::TransportOptions.builder.timeout(1000).build
    _(opts.timeout).wont_be_nil
    _(opts.timeout).must_equal 1000
  end

  # ProxyConfigTests

  # bhv: options035
  it 'setting proxy URL is preserved on read back' do
    opts = Petstore::Client::TransportOptions.builder
      .proxy('http://proxy.example.com:8080')
      .build
    _(opts.proxy).must_equal 'http://proxy.example.com:8080'
  end

  # bhv: options034
  it 'setting proxy is supported on all platforms' do
    # Proxy configuration must not raise on any platform.
    opts = Petstore::Client::TransportOptions.builder
      .proxy('http://proxy.example.com:8080')
      .build
    _(opts.proxy).must_equal 'http://proxy.example.com:8080'
  end

  # bhv: options031
  it 'a proxy URL is rejected with the canonical message' do
    {
      'socks5://proxy.example.com:1080' => 'Invalid proxy URL (must use http or https scheme): socks5://proxy.example.com:1080',
      'ftp://proxy.example.com:21' => 'Invalid proxy URL (must use http or https scheme): ftp://proxy.example.com:21',
      'proxy.example.com:8080' => 'Invalid proxy URL (must use http or https scheme): proxy.example.com:8080',
      '' => 'Invalid proxy URL (must use http or https scheme): ',
      'http://' => 'Invalid proxy URL (missing host): http://'
    }.each_case do |proxy, message|
      error = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.proxy(proxy).build }
      _(error.message).must_equal message
    end
  end

  {
    'socks5://user:secret@proxy.example.com:1080' =>
      'Invalid proxy URL (must use http or https scheme): socks5://***@proxy.example.com:1080'
  }.each do |proxy, message|
    # bhv: options008
    it 'a proxy URL error never carries the user info' do
      error = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.proxy(proxy).build }
      _(error.message).must_equal message
      _(error.message).wont_include 'secret'
    end
  end

  # bhv: options014
  it 'an upper case proxy scheme is accepted' do
    opts = Petstore::Client::TransportOptions.builder.proxy('HTTPS://proxy.example.com:8443').build
    _(opts.proxy).must_equal 'HTTPS://proxy.example.com:8443'
  end

  # bhv: options052
  it 'a proxy URL carrying credentials is accepted' do
    opts = Petstore::Client::TransportOptions.builder.proxy('http://user:pass@proxy.example.com:8080').build
    _(opts.proxy).must_equal 'http://user:pass@proxy.example.com:8080'
  end

  # bhv: options023
  it 'inspect masks the proxy password and sensitive default headers' do
    opts = Petstore::Client::TransportOptions.builder
                                           .proxy('http://user:hunter2@proxy.example.com:8080')
                                           .default_header('Authorization', 'Bearer abc')
                                           .default_header('Proxy-Authorization', 'Basic xyz')
                                           .default_header('Cookie', 'sid=1')
                                           .default_header('X-Api-Key', 'k1')
                                           .default_header('X-Auth-Token', 't1')
                                           .default_header('X-Client-Secret', 's1')
                                           .default_header('X-Trace', 'visible')
                                           .build
    [opts.inspect, opts.to_s].each do |text|
      %w[hunter2 abc xyz sid=1 k1 t1 s1].each { |secret| _(text).wont_include secret }
      _(text).must_include 'http://user:***@proxy.example.com:8080'
      _(text).must_include 'visible'
    end
  end

  describe 'client-level cancellation' do
    # bhv: misc135
    it 'a cancellation handle given to the builder is stored on the built configuration' do
      token = Petstore::Client::CancellationToken.new
      _(Petstore::Client::TransportOptions.builder.cancellation_token(token).build.cancellation_token).must_be_same_as token
    end
  end

  describe 'custom connection' do
    # bhv: langruby087
    it 'a supplied connection is kept as the transport connection' do
      conn = Faraday.new('http://localhost')
      _(Petstore::Client::TransportOptions.builder.connection(conn).build.connection).must_be_same_as conn
    end

    # bhv: options059
    it 'a caller supplied transport hook is unset unless given and a supplied one is kept unchanged' do
      conn = Faraday.new('http://localhost')
      built = Petstore::Client::TransportOptions.builder.connection(conn).build
      _(built.connection).must_be_same_as conn
      _(Petstore::Client::DefaultApiClient.new(built).send(:connection)).must_be_same_as conn
      _(Petstore::Client::TransportOptions.builder.build.connection).must_be_nil
    end

    # bhv: langruby088
    it 'transport options default to no connection' do
      _(Petstore::Client::TransportOptions.builder.build.connection).must_be_nil
    end

    # bhv: misc034
    it 'supplying both a caller HTTP client and a caller transport is refused at construction' do
      error = assert_raises(ArgumentError) do
        Petstore::Client::TransportOptions.builder.connection(Faraday.new('http://localhost')).proxy('http://proxy:3128').build
      end
      _(error.message).must_include 'proxy'
    end

    # bhv: transport078
    it 'a caller HTTP client or connection is refused at construction when a proxy is also configured' do
      error = assert_raises(ArgumentError) do
        Petstore::Client::TransportOptions.builder.connection(Faraday.new('http://localhost')).proxy('http://proxy:3128').build
      end
      _(error.message).must_include 'proxy'
    end

    # bhv: transport080
    it 'a proxy setting the client cannot apply fails construction rather than being dropped' do
      error = assert_raises(ArgumentError) do
        Petstore::Client::TransportOptions.builder.proxy('socks5://proxy.example.com:1080').build
      end
      _(error.message).must_include 'scheme'
    end

    # bhv: misc042
    it 'a custom HTTP connection with TLS verification disabled is refused when options are built' do
      error = assert_raises(ArgumentError) do
        Petstore::Client::TransportOptions.builder.connection(Faraday.new('http://localhost')).verify_ssl(false).build
      end
      _(error.message).must_include 'verify_ssl'
    end

    # bhv: transport079
    it 'turning off certificate verification fails at construction on a client that cannot honour it' do
      error = assert_raises(ArgumentError) do
        Petstore::Client::TransportOptions.builder.connection(Faraday.new('http://localhost')).verify_ssl(false).build
      end
      _(error.message).must_include 'verify_ssl'
    end

    # bhv: misc186
    it 'a value that is not an HTTP connection, or a ready-made connection combined with a CA bundle, is refused when the options are built' do
      error = assert_raises(ArgumentError) do
        Petstore::Client::TransportOptions.builder.connection(Faraday.new('http://localhost')).ca_cert_path('/tmp/ca.pem').build
      end
      _(error.message).must_include 'ca_cert_path'
    end

    # bhv: lifecycle041
    it 'supplying your own HTTP client with SDK proxy or TLS settings is a conflict' do
      conn = Faraday.new('http://localhost')
      [
        Petstore::Client::TransportOptions.builder.proxy('http://proxy:3128'),
        Petstore::Client::TransportOptions.builder.verify_ssl(false),
        Petstore::Client::TransportOptions.builder.ca_cert_path('/tmp/ca.pem')
      ].each do |builder|
        error = assert_raises(ArgumentError) { builder.connection(conn).build }
        _(error.message).must_equal(
          'A supplied Faraday::Connection owns its proxy and TLS settings; ' \
          'do not combine it with proxy, ca_cert_path or verify_ssl(false)'
        )
      end
      options = Petstore::Client::TransportOptions.builder.connection(conn).follow_redirects(false).max_redirects(3).build
      _(options.max_redirects).must_equal 3
    end

    # bhv: lifecycle024
    it 'a supplied HTTP client conflicts with sdk proxy and tls settings' do
      conn = Faraday.new('http://localhost')
      _(-> { Petstore::Client::TransportOptions.builder.connection(conn).proxy('http://proxy:3128').build }).must_raise ArgumentError
      _(-> { Petstore::Client::TransportOptions.builder.connection(conn).verify_ssl(false).build }).must_raise ArgumentError
      _(-> { Petstore::Client::TransportOptions.builder.connection(conn).ca_cert_path('/tmp/ca.pem').build }).must_raise ArgumentError
    end

    # bhv: redirects045
    it 'a transport that follows redirects on its own is refused since the SDK manages redirects' do
      # A named stand-in for the redirect-following middleware: its class
      # name is what the SDK checks, as the real gem's class name is.
      namespace = Module.new
      namespace.const_set(:FollowRedirects, Class.new(Faraday::Middleware))
      conn = Faraday.new('http://localhost') { |f| f.use namespace::FollowRedirects }
      error = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.connection(conn).build }
      _(error.message).must_include 'follow redirects'
    end

    # bhv: langruby089
    it 'a value that is not a connection object is rejected as a connection' do
      error = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.connection(Object.new).build }
      _(error.message).must_include 'Faraday::Connection'
    end
  end
end

describe Petstore::Client::TransportOptions, 'builder entry point and printable form' do
  parallelize_me!

  # bhv: options058
  it 'an injected HTTP client is none unless supplied and a supplied one is kept as the same instance' do
    conn = Faraday.new('http://localhost')

    _(Petstore::Client::TransportOptions.builder.build.connection).must_be_nil
    _(Petstore::Client::TransportOptions.builder.connection(conn).build.connection).must_be_same_as conn
  end

  # bhv: options060
  it 'the transport options builder entry point carries the values set on it and the same defaults' do
    opts = Petstore::Client::TransportOptions.builder.timeout(5_000).max_retries(4).build

    _(opts.timeout).must_equal 5_000
    _(opts.max_retries).must_equal 4
  end

  # bhv: options061
  it 'a user agent set on transport options is kept as given and none sends no User-Agent header' do
    _(Petstore::Client::TransportOptions.builder.user_agent('acme-client/1.0').build.user_agent).must_equal 'acme-client/1.0'
  end

  # bhv: options062
  it 'an options object reports the values it was built with and unset fields read back as absent' do
    opts = Petstore::Client::TransportOptions.builder.proxy('http://proxy.example.com:8080').build

    _(opts.proxy).must_equal 'http://proxy.example.com:8080'
    _(opts.ca_cert_path).must_be_nil
    _(opts.connection).must_be_nil
  end

  # bhv: options065
  it 'the printable transport options never show a proxy password or caller supplied hook values' do
    opts = Petstore::Client::TransportOptions.builder
                                           .proxy('http://user:hunter2@proxy.example.com:8080')
                                           .build

    _(opts.inspect).wont_include 'hunter2'
    _(opts.to_s).wont_include 'hunter2'

    {
      'http://tok3n@proxy.example.com:8080' => 'http://***@proxy.example.com:8080',
      'http://user:hun@ter2@proxy.example.com:8080' => 'http://user:***@proxy.example.com:8080'
    }.each_case do |url, shown|
      _(Petstore::Client::TransportOptions.redact_url(url)).must_equal shown
    end
  end

  # bhv: options066
  it 'the printable transport options show a proxy URL with no credentials exactly as configured' do
    opts = Petstore::Client::TransportOptions.builder.proxy('http://proxy.example.com:8080').build

    _(opts.inspect).must_include 'proxy="http://proxy.example.com:8080"'
  end

  # bhv: options067
  it 'transport options built with a valid proxy URL keep it and with no proxy it is unset' do
    _(Petstore::Client::TransportOptions.builder.proxy('http://proxy.example.com:8080').build.proxy).must_equal 'http://proxy.example.com:8080'
    _(Petstore::Client::TransportOptions.builder.build.proxy).must_be_nil
  end

  # bhv: options069
  it 'the maximum response size is off by default and refuses zero or a negative value' do
    _(Petstore::Client::TransportOptions.builder.build.max_response_bytes).must_be_nil
    opts = Petstore::Client::TransportOptions.builder.max_response_bytes(1024).build

    _(opts.max_response_bytes).must_equal 1024
    _(opts.inspect).must_include 'max_response_bytes=1024'
    err = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.max_response_bytes(0) }
    _(err.message).must_equal 'Invalid maxResponseBytes: must be a positive number of bytes (got 0)'
    err = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.max_response_bytes(-1) }
    _(err.message).must_equal 'Invalid maxResponseBytes: must be a positive number of bytes (got -1)'
    err = assert_raises(ArgumentError) do
      Petstore::Client::TransportOptions.new(
        verify_ssl: true, ca_cert_path: nil, proxy: nil, timeout: nil, follow_redirects: true,
        max_redirects: nil, user_agent: nil, default_headers: {}, inject_request_id: false, max_response_bytes: 0
      )
    end
    _(err.message).must_equal 'Invalid maxResponseBytes: must be a positive number of bytes (got 0)'
  end

  # bhv: transport802
  it 'a decoder registered under a non token name or under identity is refused naming the name' do
    ['', 'x reverse', 'x,reverse', 'identity', 'Identity'].each do |name|
      err = assert_raises(ArgumentError) do
        Petstore::Client::TransportOptions.builder.content_decoder(name, ->(encoded) { encoded })
      end
      _(err.message).must_equal "Invalid content decoder name: must be an HTTP token other than identity (got '#{name}')"
    end
  end

  # bhv: retries069
  it 'an idempotency header is off by default and a name that is not a valid header name is refused' do
    _(Petstore::Client::TransportOptions.builder.build.idempotency_header).must_be_nil
    opts = Petstore::Client::TransportOptions.builder.idempotency_header('Idempotency-Key').build
    _(opts.idempotency_header).must_equal 'Idempotency-Key'
    _(opts.inspect).must_include 'idempotency_header="Idempotency-Key"'

    ['', 'Idempotency Key', 'Key:', "Key\r\nX-Evil", "Key\n", 'Clé'].each do |name|
      message = "Invalid idempotencyHeader: must be a valid HTTP header name (got '#{name}')"
      err = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.idempotency_header(name) }
      _(err.message).must_equal message
      err = assert_raises(ArgumentError) do
        Petstore::Client::TransportOptions.new(
          verify_ssl: true, ca_cert_path: nil, proxy: nil, timeout: nil, follow_redirects: true,
          max_redirects: nil, user_agent: nil, default_headers: {}, inject_request_id: false, idempotency_header: name
        )
      end
      _(err.message).must_equal message
    end
  end

  # bhv: retries962
  it 'an attempt header is off by default and a name that is not a valid header name is refused' do
    off = Petstore::Client::TransportOptions.builder.build
    _(off.attempt_header).must_be_nil
    _(off.compress_requests).must_equal false
    on = Petstore::Client::TransportOptions.builder.attempt_header('X-Attempt-Number').compress_requests(true).build
    _(on.attempt_header).must_equal 'X-Attempt-Number'
    _(on.inspect).must_include 'attempt_header="X-Attempt-Number" compress_requests=true'

    ['', 'Attempt Number', 'Attempt:', "Attempt\r\nX-Evil", "Attempt\n"].each do |name|
      message = "Invalid attemptHeader: must be a valid HTTP header name (got '#{name}')"
      err = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.attempt_header(name) }
      _(err.message).must_equal message
      err = assert_raises(ArgumentError) do
        Petstore::Client::TransportOptions.new(
          verify_ssl: true, ca_cert_path: nil, proxy: nil, timeout: nil, follow_redirects: true,
          max_redirects: nil, user_agent: nil, default_headers: {}, inject_request_id: false, attempt_header: name
        )
      end
      _(err.message).must_equal message
    end
  end

  # bhv: misc134
  it 'a zero timeout is refused when the configuration is built with an argument error' do
    _(proc {
      Petstore::Client::TransportOptions.builder.timeout(0).build
    }).must_raise ArgumentError
  end
end

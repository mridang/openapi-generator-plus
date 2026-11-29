# frozen_string_literal: true

require 'minitest/autorun'
require 'petstore_client'

describe Petstore::Client::TransportOptions do
  parallelize_me!

  it 'bhv_misc_180 the inspect form shows the values of non-sensitive default headers and hides sensitive ones' do
    options = Petstore::Client::TransportOptions.builder
                                           .default_header('X-Visible', 'shown-value')
                                           .default_header('Authorization', 'Bearer hidden-secret')
                                           .build

    _(options.inspect).must_include 'shown-value'
    _(options.inspect).wont_include 'hidden-secret'
  end

  it 'bhv_misc_051 an unknown option is refused by the builder rather than ignored' do
    _ { Petstore::Client::TransportOptions.builder.no_such_option(1) }.must_raise NoMethodError
  end

  it 'bhv_options_043 verify_ssl defaults to true' do
    opts = Petstore::Client::TransportOptions.builder.build
    _(opts.verify_ssl).must_equal true
  end

  it 'bhv_options_018 ca_cert_path defaults to null' do
    opts = Petstore::Client::TransportOptions.builder.build
    _(opts.ca_cert_path).must_be_nil
  end

  it 'bhv_options_032 proxy defaults to null' do
    opts = Petstore::Client::TransportOptions.builder.build
    _(opts.proxy).must_be_nil
  end

  it 'bhv_options_038 timeout defaults to 60000ms' do
    opts = Petstore::Client::TransportOptions.builder.build
    _(opts.timeout).must_equal 60_000
  end

  it 'bhv_options_020 follow_redirects defaults to true' do
    opts = Petstore::Client::TransportOptions.builder.build
    _(opts.follow_redirects).must_equal true
  end

  it 'bhv_options_025 max_redirects defaults to null' do
    opts = Petstore::Client::TransportOptions.builder.build
    _(opts.max_redirects).must_be_nil
  end

  it 'bhv_options_041 user_agent defaults to non-empty string' do
    opts = Petstore::Client::TransportOptions.builder.build
    _(opts.user_agent).wont_be_nil
    _(opts.user_agent).wont_be_empty
  end

  it 'bhv_options_042 user_agent defaults to the published gem name, the version and the language' do
    opts = Petstore::Client::TransportOptions.builder.build
    _(opts.user_agent).must_equal 'petstore_client/1.0.0 (ruby)'
    _(opts.user_agent).must_match(%r{\A[A-Za-z0-9_.-]+/\d+\.\d+\.\d+\S* \(ruby\)\z})
  end

  it 'bhv_options_019 default_headers defaults to empty map' do
    opts = Petstore::Client::TransportOptions.builder.build
    _(opts.default_headers).must_be_empty
  end

  it 'bhv_options_068 a SOCKS proxy is refused at construction with the documented message' do
    err = assert_raises(ArgumentError) do
      Petstore::Client::TransportOptions.builder.proxy('socks5://proxy.example.com:1080')
    end

    _(err.message).must_equal 'Invalid proxy URL (must use http or https scheme): socks5://proxy.example.com:1080'
  end

  it 'bhv_options_022 inject_request_id defaults to false' do
    opts = Petstore::Client::TransportOptions.builder.build
    _(opts.inject_request_id).must_equal false
  end

  it 'bhv_options_026 max_retries defaults to 2' do
    _(Petstore::Client::TransportOptions.builder.build.max_retries).must_equal 2
  end

  it 'bhv_options_007 max_retries accepts zero to turn retries off' do
    _(Petstore::Client::TransportOptions.builder.max_retries(0).build.max_retries).must_equal 0
  end

  it 'bhv_options_027 rejects an invalid max_retries through the builder' do
    [-1, 1.5, '2', nil].each_case do |bad|
      err = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.max_retries(bad) }
      _(err.message).must_include 'Invalid max_retries'
    end
  end

  it 'bhv_options_064 shows max_retries in inspect' do
    _(Petstore::Client::TransportOptions.builder.max_retries(4).build.inspect).must_include 'max_retries=4'
  end

  it 'bhv_options_017 builder sets all fields' do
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

  it 'bhv_options_021 follow_redirects defaults to true with null max_redirects' do
    opts = Petstore::Client::TransportOptions.builder
      .follow_redirects(true)
      .build

    _(opts.follow_redirects).must_equal true
    _(opts.max_redirects).must_be_nil
  end

  it 'bhv_transport_057 sensitive header names include the static triple' do
    _(Petstore::Client::TransportOptions.sensitive_header?('Authorization')).must_equal true
    _(Petstore::Client::TransportOptions.sensitive_header?('Proxy-Authorization')).must_equal true
    _(Petstore::Client::TransportOptions.sensitive_header?('Cookie')).must_equal true
    _(Petstore::Client::TransportOptions.sensitive_header?('Accept')).must_equal false
  end

  it 'bhv_options_033 rejects a timeout below one millisecond with the canonical message' do
    assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.timeout(-1) }
    err = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.timeout(-5) }
    _(err.message).must_equal 'Invalid timeout: must be at least one millisecond (got -5)'
    err = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.timeout(0) }
    _(err.message).must_equal 'Invalid timeout: must be at least one millisecond (got 0)'
    err = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.timeout(0.5) }
    _(err.message).must_equal 'Invalid timeout: must be at least one millisecond (got 0.5)'
  end

  it 'bhv_options_045 a negative maxRedirects is rejected at configuration' do
    err = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.max_redirects(-1) }
    _(err.message).must_equal 'Invalid maxRedirects: must not be negative (got -1)'
    _(Petstore::Client::TransportOptions.builder.max_redirects(0).build.max_redirects).must_equal 0
  end

  it 'bhv_options_047 a negative timeout is rejected at configuration' do
    err = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.timeout(-1) }
    _(err.message).must_equal 'Invalid timeout: must be at least one millisecond (got -1)'
  end

  it 'bhv_options_051 a proxy URL with a scheme other than http or https is rejected' do
    err = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.proxy('ftp://proxy.example.com') }
    _(err.message).must_equal 'Invalid proxy URL (must use http or https scheme): ftp://proxy.example.com'
  end

  # An invalid proxy URL is the caller's mistake, so it raises ArgumentError, never an SDK error.
  it 'bhv_options_024 invalid proxy URL throws error' do
    error = assert_raises(ArgumentError) do
      Petstore::Client::TransportOptions.builder.proxy('not-a-url').build
    end
    _(error).must_be_instance_of ArgumentError
    _(error).wont_be_kind_of ::Petstore::Client::Errors::OpenAPIError
  end

  it 'bhv_misc_298 a malformed proxy URL fails with the invalid proxy URL error' do
    error = assert_raises(ArgumentError) do
      Petstore::Client::TransportOptions.builder.proxy('not-a-url').build
    end
    _(error.message).must_match(/\AInvalid proxy URL/)
  end

  it 'bhv_options_013 unparseable proxy URL raises ArgumentError, not URI::InvalidURIError' do
    error = assert_raises(ArgumentError) do
      Petstore::Client::TransportOptions.builder.proxy('http://[bad').build
    end
    _(error).must_be_instance_of ArgumentError
  end

  it 'bhv_options_009 a proxy URL with an IPv6 literal host is accepted and kept verbatim' do
    opts = Petstore::Client::TransportOptions.builder.proxy('http://[::1]:3128').build
    _(opts.proxy).must_equal 'http://[::1]:3128'
  end

  it 'bhv_options_010 a proxy URL with an unterminated IPv6 literal is refused' do
    error = assert_raises(ArgumentError) do
      Petstore::Client::TransportOptions.builder.proxy('http://[::1:3128').build
    end
    _(error.message).must_match(%r{\AInvalid proxy URL \(.*\): http://\[::1:3128\z}m)
  end

  it 'bhv_options_046 constructing directly with a non-http proxy scheme raises ArgumentError' do
    error = assert_raises(ArgumentError) do
      Petstore::Client::TransportOptions.new(
        verify_ssl: true, ca_cert_path: nil, proxy: 'ftp://x', timeout: nil, follow_redirects: true,
        max_redirects: nil, user_agent: nil, default_headers: {}, inject_request_id: false
      )
    end
    _(error.message).must_equal 'Invalid proxy URL (must use http or https scheme): ftp://x'
  end

  it 'bhv_options_011 constructing directly with a proxy that has no host raises ArgumentError' do
    error = assert_raises(ArgumentError) do
      Petstore::Client::TransportOptions.new(
        verify_ssl: true, ca_cert_path: nil, proxy: 'http:///path', timeout: nil, follow_redirects: true,
        max_redirects: nil, user_agent: nil, default_headers: {}, inject_request_id: false
      )
    end
    _(error.message).must_equal 'Invalid proxy URL (missing host): http:///path'
  end

  it 'bhv_misc_056 clearing the proxy with nil removes a proxy set earlier and an empty string is not a way to clear it' do
    set = Petstore::Client::TransportOptions.builder.proxy('http://proxy.example.com:8080')
    _(set.proxy(nil).build.proxy).must_be_nil
    assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.proxy('').build }
    opts = Petstore::Client::TransportOptions.builder.proxy(nil).build
    _(opts.proxy).must_be_nil
  end

  it 'bhv_options_030 null proxy URL is accepted' do
    opts = Petstore::Client::TransportOptions.builder.proxy(nil).build
    _(opts.proxy).must_be_nil
  end

  it 'bhv_options_015 builder methods return the same builder instance' do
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

  it 'bhv_options_012 accumulates headers from default_header calls' do
    opts = Petstore::Client::TransportOptions.builder
      .default_header('X-First', 'one')
      .default_header('X-Second', 'two')
      .build

    _(opts.default_headers.size).must_equal 2
    _(opts.default_headers['X-First']).must_equal 'one'
    _(opts.default_headers['X-Second']).must_equal 'two'
  end

  it 'bhv_options_028 merges headers from default_headers call' do
    opts = Petstore::Client::TransportOptions.builder
      .default_header('X-First', 'one')
      .default_headers({ 'X-Second' => 'two', 'X-Third' => 'three' })
      .build

    _(opts.default_headers.size).must_equal 3
    _(opts.default_headers['X-First']).must_equal 'one'
    _(opts.default_headers['X-Second']).must_equal 'two'
    _(opts.default_headers['X-Third']).must_equal 'three'
  end

  it 'bhv_options_029 modifying source map does not affect built options' do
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

  it 'bhv_options_016 builder produces independent instances' do
    builder = Petstore::Client::TransportOptions.builder.verify_ssl(false)
    first = builder.build
    second = builder.build

    _(first.verify_ssl).must_equal second.verify_ssl
    _(first).wont_be_same_as second
  end

  # TimeoutConfigTests

  it 'bhv_options_039 timeout defaults to 60000ms' do
    # Default TransportOptions applies a 60-second timeout.
    opts = Petstore::Client::TransportOptions.builder.build
    _(opts.timeout).must_equal 60_000
  end

  it 'bhv_options_037 timeout can be explicitly set to nil for no timeout' do
    opts = Petstore::Client::TransportOptions.builder.timeout(nil).build
    _(opts.timeout).must_be_nil
  end

  it 'bhv_options_036 setting timeout to 5000 is accessible' do
    opts = Petstore::Client::TransportOptions.builder.timeout(5000).build
    _(opts.timeout).must_equal 5000
  end

  it 'bhv_options_040 timeout field is named exactly timeout' do
    # Verify via the reader that the field is named :timeout (not :open_timeout or :connection_timeout).
    opts = Petstore::Client::TransportOptions.builder.timeout(1000).build
    _(opts.timeout).wont_be_nil
    _(opts.timeout).must_equal 1000
  end

  # ProxyConfigTests

  it 'bhv_options_035 setting proxy URL is preserved on read-back' do
    opts = Petstore::Client::TransportOptions.builder
      .proxy('http://proxy.example.com:8080')
      .build
    _(opts.proxy).must_equal 'http://proxy.example.com:8080'
  end

  it 'bhv_options_034 setting proxy is supported on all platforms' do
    # Proxy configuration must not raise on any platform.
    opts = Petstore::Client::TransportOptions.builder
      .proxy('http://proxy.example.com:8080')
      .build
    _(opts.proxy).must_equal 'http://proxy.example.com:8080'
  end

  it 'bhv_options_031 rejects an invalid proxy with its canonical message' do
    {
      'socks5://proxy.example.com:1080' => 'Invalid proxy URL (must use http or https scheme): socks5://proxy.example.com:1080',
      'ftp://proxy.example.com:21' => 'Invalid proxy URL (must use http or https scheme): ftp://proxy.example.com:21',
      'proxy.example.com:8080' => 'Invalid proxy URL (must use http or https scheme): proxy.example.com:8080',
      '' => 'Invalid proxy URL (must use http or https scheme): ',
      'http://' => 'Invalid proxy URL (missing host): http://'
    }.each_case do |proxy, message|
      error = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.proxy(proxy) }
      _(error.message).must_equal message
    end
  end

  {
    'socks5://user:secret@proxy.example.com:1080' =>
      'Invalid proxy URL (must use http or https scheme): socks5://***@proxy.example.com:1080'
  }.each do |proxy, message|
    it "bhv_options_008 masks the userinfo of the proxy #{proxy.inspect} in the error" do
      error = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.proxy(proxy) }
      _(error.message).must_equal message
      _(error.message).wont_include 'secret'
    end
  end

  it 'bhv_options_014 accepts an upper-case proxy scheme and keeps it as given' do
    opts = Petstore::Client::TransportOptions.builder.proxy('HTTPS://proxy.example.com:8443').build
    _(opts.proxy).must_equal 'HTTPS://proxy.example.com:8443'
  end

  it 'bhv_options_052 accepts proxy credentials in the URL' do
    opts = Petstore::Client::TransportOptions.builder.proxy('http://user:pass@proxy.example.com:8080').build
    _(opts.proxy).must_equal 'http://user:pass@proxy.example.com:8080'
  end

  it 'bhv_options_023 inspect and to_s hide the proxy password and sensitive header values' do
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
    it 'bhv_misc_135 a client-level cancellation token given to the builder is stored on the options' do
      token = Petstore::Client::CancellationToken.new
      _(Petstore::Client::TransportOptions.builder.cancellation_token(token).build.cancellation_token).must_be_same_as token
    end
  end

  describe 'custom connection' do
    it 'bhv_langruby_087 keeps the supplied connection' do
      conn = Faraday.new('http://localhost')
      _(Petstore::Client::TransportOptions.builder.connection(conn).build.connection).must_be_same_as conn
    end

    it 'bhv_options_059 a supplied connection is kept unchanged on the built options and is unset by default' do
      conn = Faraday.new('http://localhost')
      built = Petstore::Client::TransportOptions.builder.connection(conn).build
      _(built.connection).must_be_same_as conn
      _(Petstore::Client::DefaultApiClient.new(built).send(:connection)).must_be_same_as conn
      _(Petstore::Client::TransportOptions.builder.build.connection).must_be_nil
    end

    it 'bhv_langruby_088 defaults to no connection' do
      _(Petstore::Client::TransportOptions.builder.build.connection).must_be_nil
    end

    it 'bhv_misc_034 a caller HTTP client combined with a caller transport is refused when the client is built' do
      error = assert_raises(ArgumentError) do
        Petstore::Client::TransportOptions.builder.connection(Faraday.new('http://localhost')).proxy('http://proxy:3128').build
      end
      _(error.message).must_include 'proxy'
    end

    it 'bhv_transport_078 rejects a connection combined with a proxy' do
      error = assert_raises(ArgumentError) do
        Petstore::Client::TransportOptions.builder.connection(Faraday.new('http://localhost')).proxy('http://proxy:3128').build
      end
      _(error.message).must_include 'proxy'
    end

    it 'bhv_transport_080 rejects a proxy setting the client cannot apply instead of dropping it' do
      error = assert_raises(ArgumentError) do
        Petstore::Client::TransportOptions.builder.proxy('socks5://proxy.example.com:1080').build
      end
      _(error.message).must_include 'scheme'
    end

    it 'bhv_misc_042 a custom connection combined with disabled TLS verification is refused and the error names the setting' do
      error = assert_raises(ArgumentError) do
        Petstore::Client::TransportOptions.builder.connection(Faraday.new('http://localhost')).verify_ssl(false).build
      end
      _(error.message).must_include 'verify_ssl'
    end

    it 'bhv_transport_079 rejects a connection combined with disabled TLS verification' do
      error = assert_raises(ArgumentError) do
        Petstore::Client::TransportOptions.builder.connection(Faraday.new('http://localhost')).verify_ssl(false).build
      end
      _(error.message).must_include 'verify_ssl'
    end

    it 'bhv_misc_186 rejects a connection combined with a CA bundle' do
      error = assert_raises(ArgumentError) do
        Petstore::Client::TransportOptions.builder.connection(Faraday.new('http://localhost')).ca_cert_path('/tmp/ca.pem').build
      end
      _(error.message).must_include 'ca_cert_path'
    end

    it 'bhv_lifecycle_041 a supplied connection with SDK proxy, TLS or redirect settings is rejected with a conflict error' do
      conn = Faraday.new('http://localhost')
      _(-> { Petstore::Client::TransportOptions.builder.connection(conn).proxy('http://proxy:3128').build }).must_raise ArgumentError
      _(-> { Petstore::Client::TransportOptions.builder.connection(conn).verify_ssl(false).build }).must_raise ArgumentError
      _(-> { Petstore::Client::TransportOptions.builder.connection(conn).ca_cert_path('/tmp/ca.pem').build }).must_raise ArgumentError
    end

    it 'bhv_lifecycle_024 a supplied connection conflicts with the sdk proxy and tls settings' do
      conn = Faraday.new('http://localhost')
      _(-> { Petstore::Client::TransportOptions.builder.connection(conn).proxy('http://proxy:3128').build }).must_raise ArgumentError
      _(-> { Petstore::Client::TransportOptions.builder.connection(conn).verify_ssl(false).build }).must_raise ArgumentError
      _(-> { Petstore::Client::TransportOptions.builder.connection(conn).ca_cert_path('/tmp/ca.pem').build }).must_raise ArgumentError
    end

    it 'bhv_redirects_045 rejects a connection that follows redirects on its own' do
      # A named stand-in for the redirect-following middleware: its class
      # name is what the SDK checks, as the real gem's class name is.
      namespace = Module.new
      namespace.const_set(:FollowRedirects, Class.new(Faraday::Middleware))
      conn = Faraday.new('http://localhost') { |f| f.use namespace::FollowRedirects }
      error = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.connection(conn).build }
      _(error.message).must_include 'follow redirects'
    end

    it 'bhv_langruby_089 rejects an object that is not a connection' do
      error = assert_raises(ArgumentError) { Petstore::Client::TransportOptions.builder.connection(Object.new).build }
      _(error.message).must_include 'Faraday::Connection'
    end
  end
end

describe Petstore::Client::TransportOptions, 'builder entry point and printable form' do
  parallelize_me!

  it 'bhv_options_058 an injected connection is none unless supplied, and a supplied one is kept as the same instance' do
    conn = Faraday.new('http://localhost')

    _(Petstore::Client::TransportOptions.builder.build.connection).must_be_nil
    _(Petstore::Client::TransportOptions.builder.connection(conn).build.connection).must_be_same_as conn
  end

  it 'bhv_options_060 the builder entry point carries the values set on it' do
    opts = Petstore::Client::TransportOptions.builder.timeout(5_000).max_retries(4).build

    _(opts.timeout).must_equal 5_000
    _(opts.max_retries).must_equal 4
  end

  it 'bhv_options_061 a user agent set on the builder is kept as given' do
    _(Petstore::Client::TransportOptions.builder.user_agent('acme-client/1.0').build.user_agent).must_equal 'acme-client/1.0'
  end

  it 'bhv_options_062 an options object reports the values it was built with and unset fields read back as nil' do
    opts = Petstore::Client::TransportOptions.builder.proxy('http://proxy.example.com:8080').build

    _(opts.proxy).must_equal 'http://proxy.example.com:8080'
    _(opts.ca_cert_path).must_be_nil
    _(opts.connection).must_be_nil
  end

  it 'bhv_options_065 the printable form of transport options never shows a proxy password' do
    opts = Petstore::Client::TransportOptions.builder
                                           .proxy('http://user:hunter2@proxy.example.com:8080')
                                           .build

    _(opts.inspect).wont_include 'hunter2'
    _(opts.to_s).wont_include 'hunter2'
  end

  it 'bhv_options_066 the printable form shows a proxy URL with no credentials exactly as configured' do
    opts = Petstore::Client::TransportOptions.builder.proxy('http://proxy.example.com:8080').build

    _(opts.inspect).must_include 'proxy="http://proxy.example.com:8080"'
  end

  it 'bhv_options_067 a valid proxy URL is kept and with no proxy the proxy is unset' do
    _(Petstore::Client::TransportOptions.builder.proxy('http://proxy.example.com:8080').build.proxy).must_equal 'http://proxy.example.com:8080'
    _(Petstore::Client::TransportOptions.builder.build.proxy).must_be_nil
  end

  it 'bhv_options_069 max_response_bytes defaults to none, round-trips and refuses a zero or negative value' do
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

  it 'bhv_transport_802 a content decoder name that is not an HTTP token or is identity is refused' do
    ['', 'x reverse', 'x,reverse', 'identity', 'Identity'].each do |name|
      err = assert_raises(ArgumentError) do
        Petstore::Client::TransportOptions.builder.content_decoder(name, ->(encoded) { encoded })
      end
      _(err.message).must_equal "Invalid content decoder name: must be an HTTP token other than identity (got '#{name}')"
    end
  end

  it 'bhv_misc_134 a zero timeout is refused with an argument error when the configuration is built' do
    _(proc {
      Petstore::Client::TransportOptions.builder.timeout(0).build
    }).must_raise ArgumentError
  end
end

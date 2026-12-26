# frozen_string_literal: true

require 'etc'
require 'securerandom'
require 'socket'

# Every dependency an emitted test loads is listed, with the test that needs
# it, in .openapi-generator/DEV-DEPENDENCIES. A client keep-lists its own
# Gemfile, so a dependency the generator started using is missing there until
# someone copies it across -- and the whole suite then dies with a LoadError
# from whichever require happened to come first. Probing them together turns
# that into one message naming the file to reconcile against.
DEV_DEPENDENCIES = '.openapi-generator/DEV-DEPENDENCIES'

REQUIRED_TEST_GEMS = {
  'simplecov' => 'simplecov',
  'simplecov-cobertura' => 'simplecov-cobertura',
  'minitest/autorun' => 'minitest',
  'minitest/reporters' => 'minitest-reporters',
  'better_junit' => 'better_coverage',
  'testcontainers' => 'testcontainers',
  'docker' => 'docker-api',
  'faker' => 'faker',
  'opentelemetry/sdk' => 'opentelemetry-sdk',
  'opentelemetry-metrics-sdk' => 'opentelemetry-metrics-sdk'
}.freeze

missing_test_gems = REQUIRED_TEST_GEMS.filter_map do |feature, gem_name|
  require feature
  nil
rescue LoadError
  gem_name
end

unless missing_test_gems.empty?
  raise "Missing test dependencies: #{missing_test_gems.join(', ')}. Every dependency the " \
        "generated tests load is listed in #{DEV_DEPENDENCIES}; add the missing entries to " \
        "this project's Gemfile and run bundle install."
end

SimpleCov.start do
  formatter SimpleCov::Formatter::CoberturaFormatter
  coverage_dir '.out'
  add_filter '/test/'
  track_files 'lib/**/*.rb'
end

$LOAD_PATH.unshift File.expand_path('../lib', File.dirname(__FILE__))

require 'minitest/reporters'
require 'better_junit'

Minitest::Reporters.use! [
  Minitest::Reporters::DefaultReporter.new,
  MinitestPlus::BetterJUnit.new(path: '.out/reports/junit.xml')
]

require 'minitest/autorun'
require 'minitest/pride'

# Run parallelizable test classes (those that call `parallelize_me!`) across
# all available CPU cores. The previous attempt at this failed because rake
# exited 1: Minitest.after_run hooks were running in the wrong order (network
# removal before container stops). That ordering is now fixed below — the
# CHASM.stop re-registration runs LAST (so via Minitest's LIFO it fires
# FIRST), detaching the container before PROXY_NETWORK.remove is invoked.
Minitest.parallel_executor = Minitest::Parallel::Executor.new(Etc.nprocessors)

require 'testcontainers'
require 'docker'
require 'net/http'
require 'petstore_client'

host_app_path = ENV['HOST_APP_PATH'] || Dir.pwd

# CHASM_HTTP_URL and PROXY_URL point at instances that are already running,
# with the other variables the tests read already set beside them; nothing is
# started.
shared_helpers = ENV.key?('CHASM_HTTP_URL') && ENV.key?('PROXY_URL')

unless shared_helpers
  spec_path = File.join(host_app_path, 'test', 'fixtures', 'openapi.yaml')
  chasm_cert_path = File.join(host_app_path, 'test', 'fixtures', 'certs', 'server.pem')
  chasm_key_path = File.join(host_app_path, 'test', 'fixtures', 'certs', 'server-key.pem')

  CHASM = Testcontainers::DockerContainer.new('mridang/chasm:1.3.0')
  CHASM.with_exposed_port(4010)
  CHASM.with_exposed_port(8443)
  CHASM.with_filesystem_binds([
                                "#{spec_path}:/tmp/openapi.yaml:ro",
                                "#{chasm_cert_path}:/certs/cert.pem:ro",
                                "#{chasm_key_path}:/certs/key.pem:ro"
                              ])
  CHASM.with_command(
    'mock', '/tmp/openapi.yaml', '--host', '0.0.0.0',
    '--tls-cert', '/certs/cert.pem',
    '--tls-key', '/certs/key.pem',
    '--tls-port', '8443'
  )
  CHASM.with_wait_for(:logs, /Listening on/, timeout: 120)

  CHASM.start

  # Use Minitest.after_run instead of at_exit to stop Chasm AFTER tests complete.
  # at_exit hooks run in LIFO order, and minitest/autorun registers its at_exit
  # (which runs the tests) before ours, so at_exit { CHASM.stop } would stop
  # Chasm before the tests even start.
  Minitest.after_run { CHASM.stop }

  # Ruby testcontainers does not respect TESTCONTAINERS_HOST_OVERRIDE like other
  # language implementations, so we read it ourselves for DooD compatibility.
  chasm_host = ENV['TESTCONTAINERS_HOST_OVERRIDE'] || CHASM.host
  chasm_port = CHASM.mapped_port(4010)
  chasm_tls_port = CHASM.mapped_port(8443)
  chasm_url = "http://#{chasm_host}:#{chasm_port}"

  ENV['API_BASE_URL'] = chasm_url
  ENV['CHASM_HTTP_URL'] = "http://#{chasm_host}:#{chasm_port}"
  ENV['CHASM_HTTPS_URL'] = "https://#{chasm_host}:#{chasm_tls_port}"
  ENV['CHASM_INTERNAL_HTTP_URL'] = 'http://chasm:4010'
  ENV['CHASM_INTERNAL_HTTPS_URL'] = 'https://chasm:8443'
end

chasm_url = ENV.fetch('CHASM_HTTP_URL')

# The Configuration every integration test uses: the Chasm mock server plus
# the bearer token its fixtures expect. There is no process-wide default
# Configuration, so each API instance is handed this one explicitly.
TEST_CONFIGURATION = Petstore::Client::Configuration.builder
                                                  .base_url(chasm_url)
                                                  .default_header('Authorization', 'Bearer test-token')
                                                  .build

unless shared_helpers
  # Create a shared Docker network for proxy tests so Squid can reach Chasm
  # directly via container alias, avoiding host.docker.internal DNS issues.
  # Register the network removal hook BEFORE the container stop hooks so it
  # runs LAST in Minitest's LIFO after_run order — otherwise the network
  # removal fails with 403 Forbidden because containers are still connected.
  PROXY_NETWORK = Docker::Network.create("proxy-test-network-#{SecureRandom.hex(4)}")
  Minitest.after_run { PROXY_NETWORK.remove }

  PROXY_NETWORK.connect(CHASM._container.id, {}, { 'EndpointConfig' => { 'Aliases' => ['chasm'] } })

  # ubuntu/squid declares VOLUME /var/log/squid and VOLUME /var/spool/squid, so
  # every proxy container Docker creates leaves two anonymous volumes behind
  # after the suite stops it. testcontainers-core 0.2 has no tmpfs setter, so the
  # Tmpfs host config is added to this one container's create options. mode=1777
  # because squid drops to the unprivileged `proxy` user before it opens its logs.
  module SquidTmpfs
    TMPFS = { '/var/log/squid' => 'rw,mode=1777', '/var/spool/squid' => 'rw,mode=1777' }.freeze

    def _container_create_options
      options = super
      options['HostConfig'] = (options['HostConfig'] || {}).merge('Tmpfs' => TMPFS)
      options
    end
  end

  # Start Squid proxy
  squid_conf_path = File.join(host_app_path, 'test', 'fixtures', 'proxy', 'squid.conf')

  SQUID = Testcontainers::DockerContainer.new('ubuntu/squid:6.10-24.10_beta')
  SQUID.singleton_class.prepend(SquidTmpfs)
  SQUID.with_exposed_ports(3128, 3129)
  SQUID.with_filesystem_binds(["#{squid_conf_path}:/etc/squid/squid.conf:ro"])

  SQUID.start
  Minitest.after_run { SQUID.stop }

  PROXY_NETWORK.connect(SQUID._container.id)

  # CHASM.stop was previously registered above with the container creation
  # (line ~59). Re-register here so it runs BEFORE PROXY_NETWORK.remove
  # (LIFO: last-registered runs first). The earlier registration is now a
  # fallback; this re-add ensures the container detaches before network teardown.
  Minitest.after_run do
    CHASM.stop
  rescue StandardError
    nil
  end

  squid_host = ENV['TESTCONTAINERS_HOST_OVERRIDE'] || SQUID.host
  # The port is open before Squid serves, so readiness is an answer from the
  # proxy itself: 400 for a request that names no target.
  deadline = Process.clock_gettime(Process::CLOCK_MONOTONIC) + 60
  [3128, 3129].each do |port|
    status = begin
      Net::HTTP.start(squid_host, SQUID.mapped_port(port), nil, open_timeout: 5, read_timeout: 5) { |http| http.get('/').code }
    rescue IOError, SystemCallError, Timeout::Error => e
      e.class.name
    end
    next if status == '400'
    raise "Squid did not serve port #{port} within 60 seconds: #{status}" if Process.clock_gettime(Process::CLOCK_MONOTONIC) > deadline

    sleep 0.1
    redo
  end

  ENV['PROXY_URL'] = "http://#{squid_host}:#{SQUID.mapped_port(3128)}"
  # host:port of the fixture proxy port that requires Basic proxy credentials.
  ENV['PROXY_AUTH_HOST_PORT'] = "#{squid_host}:#{SQUID.mapped_port(3129)}"
end

ENV['CA_CERT_PATH'] = File.join(Dir.pwd, 'test', 'fixtures', 'certs', 'ca.pem')

# An observer whose finish always fails.
class FailingCallObserver
  def finish(_outcome)
    raise 'finish failed'
  end
end

# A call hook that adds a header and returns no observer, so a chain skips it.
class SilentCallHook
  def start(_info, headers)
    headers['X-Silent'] = 'yes'
    nil
  end
end

# A call hook whose observer fails when it finishes.
class FailingFinishCallHook
  def start(_info, _headers)
    FailingCallObserver.new
  end
end

# A Faraday connection that records each close instead of closing, so a test
# can see whether the SDK closed a connection it was handed.
class RecordingCloseConnection < Faraday::Connection
  def closes
    @closes ||= []
  end

  def close
    closes << true
  end
end

# A DefaultApiClient that owns the Faraday connection it is given: the
# connection is built by the client's own seam rather than supplied through
# TransportOptions (a supplied connection belongs to the caller and is never
# closed by the client), so closing the client closes this connection.
class OwnedConnectionApiClient < Petstore::Client::DefaultApiClient
  def initialize(transport_options, connection)
    super(transport_options)
    @owned_connection = connection
  end

  private

  def build_connection
    @owned_connection
  end
end

# A DefaultApiClient whose retry waits are recorded in +pauses+ instead of
# slept, and whose backoff jitter is +jitter_sample+ when one is given.
class SeamDefaultApiClient < Petstore::Client::DefaultApiClient
  attr_reader :pauses

  def initialize(transport_options = nil, jitter_sample: nil, on_pause: nil)
    super(transport_options)
    @pauses = []
    @jitter_sample = jitter_sample
    @on_pause = on_pause
  end

  private

  def pause(seconds)
    @pauses << seconds
    @on_pause&.call(seconds)
  end

  def jitter_sample
    @jitter_sample || super
  end
end

# A call hook that records what it is told, for the tests of the hook. It runs
# +edit+ with the headers when it starts and writes to +log+, when given, the
# order in which it started, was told of a retry and finished. Its observer
# raises +fail_on_retry+, when set, from the retry notification.
class RecordingCallHook
  attr_reader :infos, :seen_headers, :outcomes, :retries
  attr_accessor :fail_on_retry

  def initialize(name = nil, log = nil, &edit)
    @name = name
    @log = log
    @edit = edit
    @infos = [] # : Array[untyped]
    @seen_headers = [] # : Array[Hash[String, String]]
    @outcomes = [] # : Array[untyped]
    @retries = [] # : Array[untyped]
  end

  def start(info, headers)
    @infos << info
    @seen_headers << headers.dup
    @log&.push("start #{@name}")
    @edit&.call(headers)
    RecordingCallObserver.new(self)
  end

  def retried(info)
    @retries << info
    @log&.push("retry #{@name}")
    raise fail_on_retry if fail_on_retry
  end

  def finished(outcome)
    @outcomes << outcome
    @log&.push("finish #{@name}")
  end
end

# The observer a RecordingCallHook returns.
class RecordingCallObserver
  def initialize(hook)
    @hook = hook
  end

  def retry(info)
    @hook.retried(info)
  end

  def finish(outcome)
    @hook.finished(outcome)
  end
end

# An in-process HTTP/1.1 server on a raw socket, so a test can stall a body,
# cut it short or reset the connection, which neither the shared mock server
# nor a plain HTTP server can do. +script+ runs once per connection with the
# server, the socket, the number of the hit and the request head.
# A hand-written clock that stands still until a test moves it. It is the +clock+ a fake
# API client carries, so no test sleeps for real or stubs the time methods. +sleeps+
# records each wait, and a wait moves the clock on by its length.
class FakeClock
  attr_reader :sleeps

  def initialize(seconds = Time.now.to_f)
    @seconds = seconds.to_f
    @sleeps = []
  end

  def set(seconds)
    @seconds = seconds.to_f
    self
  end

  def advance(seconds)
    @seconds += seconds
    self
  end

  def now
    Time.at(@seconds)
  end

  def monotonic
    @seconds
  end

  def sleep(seconds)
    @sleeps << seconds
    @seconds += seconds
    seconds
  end
end

class RawServer
  attr_reader :hits, :heads

  # Starts a server that runs +script+ for every connection it accepts.
  def self.serve(&)
    new(&)
  end

  def initialize(&script)
    @listener = TCPServer.new('127.0.0.1', 0) # steep:ignore UnexpectedPositionalArgument
    @script = script
    @lock = Mutex.new
    @hits = 0
    @heads = [] # : Array[String]
    @release = Queue.new
    @client_gone = Queue.new
    @acceptor = Thread.new { accept_loop }
  end

  def port
    @listener.addr[1]
  end

  def url(path)
    "http://127.0.0.1:#{port}#{path}"
  end

  # Lets a script that waits on the test carry on; also done when the server closes.
  def release!
    @release.close
  end

  def released?
    @release.closed?
  end

  # Waits until the test releases the script, or for 20 seconds.
  def await_release
    @release.pop(timeout: 20)
    nil
  end

  # Called by a script whose write failed because the client dropped the connection.
  def client_gone!
    @client_gone.close
  end

  # Whether a script saw the client drop the connection, waiting up to +seconds+ for it.
  def client_gone?(seconds = 10)
    @client_gone.pop(timeout: seconds)
    @client_gone.closed?
  end

  def close
    release!
    @listener.close
    @acceptor.join(2)
  end

  private

  def accept_loop
    loop do
      socket = @listener.accept
      Thread.new(socket) { |connection| handle(connection) }
    rescue IOError, SystemCallError
      break
    end
  end

  def handle(socket)
    head = +''
    head << socket.readpartial(1) until head.end_with?("\r\n\r\n")
    hit = @lock.synchronize do
      @heads << head
      @hits += 1
    end
    @script.call(self, socket, hit, head)
  rescue IOError, SystemCallError
    nil
  ensure
    socket.close unless socket.closed?
  end
end

# What a RawServer script writes.
module RawHttp
  # The status line and headers; the connection is closed after the body.
  def self.head(socket, status, *headers)
    lines = ["HTTP/1.1 #{status} Test", *headers, 'Connection: close', '', '']
    socket.write(lines.join("\r\n"))
    socket.flush
  end

  # One chunk of a chunked body.
  def self.chunk(socket, data)
    socket.write("#{data.bytesize.to_s(16)}\r\n#{data}\r\n")
    socket.flush
  end

  # The last chunk of a chunked body.
  def self.finish(socket)
    socket.write("0\r\n\r\n")
    socket.flush
  end

  # A whole response with this media type and body.
  def self.reply(socket, status, media_type, body)
    head(socket, status, "Content-Type: #{media_type}", "Content-Length: #{body.bytesize}")
    socket.write(body)
  end

  # The header fields of a request head in the order they were sent, with lower-case names.
  def self.fields(head)
    head.split("\r\n").drop(1).map do |line|
      name, value = line.split(':', 2)
      [name.to_s.downcase, value.to_s.strip]
    end
  end

  # The body of the request a script was called for: the head says how it is framed
  # (Content-Length or chunked), and the whole body is read off the socket.
  def self.read_body(socket, head)
    lower = head.downcase
    if (length = lower[/^content-length: *(\d+)/, 1])
      return socket.read(length.to_i).to_s.b
    end
    return ''.b unless lower.include?('transfer-encoding: chunked')

    body = ''.b
    while (size = socket.gets("\r\n").to_s.strip.to_i(16)).positive?
      body << socket.read(size).to_s
      socket.read(2)
    end
    socket.gets("\r\n")
    body
  end

  # The body of a request whose header names and values were read into a Hash
  # with lower-case names.
  def self.body_of(socket, headers)
    read_body(socket, headers.map { |name, value| "#{name}: #{value}" }.join("\r\n"))
  end

  # Makes the close of the socket reset the connection instead of ending it cleanly.
  def self.reset(socket)
    socket.setsockopt(Socket::SOL_SOCKET, Socket::SO_LINGER, [1, 0].pack('ii'))
    socket.close
  end

  # A script for other tests: one chunk, then silence until the test releases the server.
  def self.one_chunk_then_hold(server, socket, _hit, _head)
    head(socket, 200, 'Transfer-Encoding: chunked')
    chunk(socket, 'tick')
    server.await_release
  end

  # A script for other tests: a complete two byte text response.
  def self.reply_ok(_server, socket, _hit, _head)
    head(socket, 200, 'Content-Type: text/plain', 'Content-Length: 2')
    socket.write('ok')
  end
end

# The HTTP server the tests of this process share. Each test mounts its handler under a path of its
# own, so no test opens a port, and none gives one back that something else could take.
class SharedServer
  def initialize
    @lock = Mutex.new
    @mounted = 0
    @handlers = {} # : Hash[String, Proc]
    @raw = RawServer.serve { |_server, socket, _hit, head| answer(socket, head) }
  end

  def mount(handler)
    @lock.synchronize do
      name = "mount-#{@mounted += 1}"
      @handlers[name] = handler
      @raw.url("/#{name}")
    end
  end

  def unmount(url)
    @lock.synchronize { @handlers.delete(url.split('/').last.to_s) }
  end

  private

  # Hands the request to the handler mounted under its first path segment, which
  # sees the head as if it had a server of its own.
  def answer(socket, head)
    name = head[%r{\A\S+ /([^/? ]*)}, 1].to_s
    handler = @lock.synchronize { @handlers[name] }
    return RawHttp.reply(socket, 404, 'text/plain', 'nothing is mounted here') unless handler

    handler.call(socket, head.sub(%r{ /#{name}/?}, ' /'))
  end
end

SHARED_SERVER = SharedServer.new

# What every test can use for its network: a handler on the shared server and an address that refuses.
module NetworkFixtures
  # Serves +handler+, which gets the socket and the request head, on the shared
  # server until the test ends and returns its base URL.
  def mount(&handler)
    url = SHARED_SERVER.mount(handler)
    (@mounts ||= []) << url
    url
  end

  # Yields a URL that refuses every connection. Its port stays bound for the
  # whole block and is never listened on, so nothing else can take it.
  def with_refused_url
    bound = Socket.new(:INET, :STREAM)
    bound.bind(Addrinfo.tcp('127.0.0.1', 0))
    yield "http://127.0.0.1:#{bound.local_address.ip_port}"
  ensure
    bound&.close
  end

  def after_teardown
    super
    @mounts&.each { |url| SHARED_SERVER.unmount(url) }
  end
end

Minitest::Test.include(NetworkFixtures)

# One request a paged-list server saw: the path, the decoded query and the headers (lower-cased names).
class SeenRequest
  attr_reader :path, :query, :headers

  def initialize(path, query, headers)
    @path = path
    @query = query
    @headers = headers
  end

  def param(name)
    query[name]
  end
end

# What a paged-list server answers: a status, a body, extra headers and a delay before it answers.
class PagedReply
  attr_reader :status, :body, :headers, :delay

  def self.ok(body, headers = {})
    new(200, body, headers, 0) # steep:ignore UnexpectedPositionalArgument
  end

  def self.status(status)
    new(status, '{}', { 'Retry-After' => '0' }, 0) # steep:ignore UnexpectedPositionalArgument
  end

  def initialize(status, body, headers, delay)
    @status = status
    @body = body
    @headers = headers
    @delay = delay
  end

  def after(seconds)
    PagedReply.new(status, body, headers, seconds)
  end
end

# An in-process server whose answer depends on the request it gets and on how many it has had, which the
# shared mock cannot do. +handler+ gets the request and its number (from 1) and returns a PagedReply; every
# request is recorded in arrival order.
class PagedServer
  attr_reader :seen

  def initialize(&handler)
    @seen = [] # : Array[SeenRequest]
    @lock = Mutex.new
    @raw = RawServer.serve do |_server, socket, _hit, head|
      request = parse(head)
      number = @lock.synchronize do
        @seen << request
        @seen.length
      end
      answer(socket, handler.call(request, number))
    end
  end

  def url
    @raw.url('')
  end

  def close
    @raw.close
  end

  # The values the requests sent for the query parameter +name+, in order.
  def params(name)
    @lock.synchronize { @seen.map { |request| request.param(name) } }
  end

  private

  def parse(head)
    lines = head.split("\r\n")
    target = lines.first.to_s.split[1].to_s
    path, raw_query = target.split('?', 2)
    query = {} # : Hash[String, String]
    raw_query.to_s.split('&').each do |pair|
      key, value = pair.split('=', 2)
      query[URI.decode_www_form_component(key.to_s)] = URI.decode_www_form_component(value.to_s)
    end
    headers = {} # : Hash[String, String]
    lines.drop(1).each do |line|
      name, value = line.split(':', 2)
      headers[name.to_s.downcase] = value.to_s.strip
    end
    SeenRequest.new(path.to_s, query, headers)
  end

  def answer(socket, reply)
    sleep reply.delay if reply.delay.positive?
    extra = reply.headers.map { |name, value| "#{name}: #{value}" }
    RawHttp.head(socket, reply.status, 'Content-Type: application/json', "Content-Length: #{reply.body.bytesize}", *extra)
    socket.write(reply.body)
  rescue IOError, SystemCallError
    nil
  end
end

# One request a ReplyServer saw: the method and the request target, the headers by lower-case name, and the body.
ReceivedRequest = Struct.new(:line, :headers, :body)

# An in-process server that answers its requests one after the other from +replies+, a status or a status with
# header lines, then with 200, and records each of them with its body. Every reply holds +body+ and asks a retry
# not to wait.
class ReplyServer
  attr_reader :requests

  def initialize(*replies, body: '{}')
    @requests = [] # : Array[ReceivedRequest]
    @lock = Mutex.new
    @raw = RawServer.serve do |_server, socket, _hit, head|
      request = received(head, RawHttp.read_body(socket, head))
      number = @lock.synchronize { (@requests << request).length }
      status, *headers = replies[number - 1] || 200
      RawHttp.head(socket, status, 'Content-Type: application/json', 'Retry-After-Ms: 0', "Content-Length: #{body.bytesize}", *headers)
      socket.write(body)
    end
  end

  def url
    @raw.url('')
  end

  def close
    @raw.close
  end

  # The value of one header in every request that carried it.
  def values(name)
    requests.filter_map { |request| request.headers[name.downcase] }
  end

  private

  def received(head, body)
    first, *lines = head.split("\r\n")
    headers = lines.to_h { |line| line.split(':', 2).then { |name, value| [name.to_s.downcase, value.to_s.strip] } }
    ReceivedRequest.new(first.to_s.delete_suffix(' HTTP/1.1'), headers, body)
  end
end

# Runs one test over a table of cases and names the case that failed. A table
# of cases is one test per behaviour, so the report carries each behaviour once
# and a failure still says which row broke.
module EachCase
  def each_case
    each do |*row|
      yield(*row)
    rescue Minitest::Assertion => e
      raise e if e.is_a?(Minitest::Skip)

      raise e.class, "case #{row.inspect}: #{e.message}", e.backtrace
    end
  end
end

Array.include(EachCase)
Hash.include(EachCase)

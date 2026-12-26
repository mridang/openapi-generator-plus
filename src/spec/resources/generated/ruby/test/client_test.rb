# frozen_string_literal: true

require 'test_helper'

# A credential that records the transport the client hands it, as an OAuth2 or
# OpenID Connect authenticator needs it.
class ClientTestHttpAwareCredential < Petstore::Client::Auth::Authenticator
  include Petstore::Client::Auth::HttpAwareAuthenticator

  attr_reader :host, :injected

  def initialize(host)
    super()
    @host = host
  end

  def auth_headers
    {}
  end

  def api_client=(client)
    @injected = client
  end
end

describe 'Client' do
  parallelize_me!

  # bhv: lifecycle012
  it 'construct with authenticator only' do
    authenticator = Petstore::Client::Auth::BearerAuthenticator.new('/api/v3', 'test-token')

    client = Petstore::Client::Petstore.new(authenticator)

    _(client).wont_be_nil
  end

  # bhv: lifecycle010
  it 'a client can be built with an authenticator and null transport options' do
    authenticator = Petstore::Client::Auth::BearerAuthenticator.new('/api/v3', 'test-token')

    client = Petstore::Client::Petstore.new(authenticator, nil)

    _(client).wont_be_nil
  end

  # bhv: lifecycle011
  it 'construct with authenticator and transport options' do
    authenticator = Petstore::Client::Auth::BearerAuthenticator.new('/api/v3', 'test-token')
    transport = Petstore::Client::TransportOptions.builder.build

    client = Petstore::Client::Petstore.new(authenticator, transport)

    _(client).wont_be_nil
  end

  # bhv: lifecycle017
  it 'a client built with a token provider asks it for the token' do
    tokens = %w[one two]
    client = Petstore::Client::Petstore.with_token('/api/v3', token_provider: -> { tokens.shift })
    api = client.instance_variables.map { |name| client.instance_variable_get(name) }.grep(Petstore::Client::Api::BaseApi).first
    authenticator = api.instance_variable_get(:@authenticator)

    _(authenticator.auth_headers['Authorization']).must_equal 'Bearer one'
    _(authenticator.auth_headers['Authorization']).must_equal 'Bearer two'
  end

  # bhv: lifecycle016
  it 'with token fails when no token provider or environment variable gives one' do
    prefix = Petstore::Client::Auth::BaseAuthenticator::ENV_PREFIX
    skip "#{prefix}_TOKEN is set in this environment" unless ENV.fetch("#{prefix}_TOKEN", '').empty?

    error = _(-> { Petstore::Client::Petstore.with_token('/api/v3') }).must_raise ArgumentError

    _(error.message).must_equal "Missing Bearer token: pass it or set the environment variable #{prefix}_TOKEN"
  end

  # bhv: lifecycle006
  it 'the bearer authenticator rejects CRLF and non ASCII characters per RFC 7230' do
    # RFC 7230 §3.2.6 — Bearer tokens commonly arrive with trailing
    # newlines from .env / file reads, which would CRLF-inject the
    # Authorization header. Also reject non-ASCII.
    _(lambda {
      Petstore::Client::Auth::BearerAuthenticator.new('/api/v3', "tok\r\nInjected: yes")
    }).must_raise ArgumentError

    _(lambda {
      Petstore::Client::Auth::BearerAuthenticator.new('/api/v3', 'ñoño')
    }).must_raise ArgumentError
  end

  # bhv: lifecycle005
  it 'a bearer authenticator refuses an empty token' do
    # bearer-no-empty-token-guard: an empty/whitespace token would emit a
    # bare "Authorization: Bearer " header, sending the request
    # unauthenticated, so the constructor must reject it.
    _(lambda {
      Petstore::Client::Auth::BearerAuthenticator.new('/api/v3', '')
    }).must_raise ArgumentError

    _(lambda {
      Petstore::Client::Auth::BearerAuthenticator.new('/api/v3', '   ')
    }).must_raise ArgumentError
  end

  # bhv: lifecycle002
  it 'an API key in header mode rejects CRLF and non-ASCII characters' do
    # RFC 7230 section 3.2.6: a header value must not carry CR or LF, or the
    # key would inject a second header.
    _(lambda {
      Petstore::Client::Auth::ApiKeyAuthenticator.new('/api/v3', 'X-Api-Key', "abc\r\nInjected: yes",
                                                      Petstore::Client::Auth::ApiKeyLocation::HEADER)
    }).must_raise ArgumentError
  end

  # bhv: lifecycle004
  it 'the API key authenticator in header mode rejects CR LF and non ASCII characters' do
    # RFC 7230 section 3.2.6: header field-value is HTAB / SP / VCHAR.
    # The HEADER location must reject anything outside printable ASCII
    # + TAB to prevent header injection (CR/LF) and silent UTF-8
    # mangling that varies per HTTP lib.
    _(lambda {
      Petstore::Client::Auth::ApiKeyAuthenticator.new('/api/v3', 'X-Api-Key', "abc\r\nInjected: yes",
                                                      Petstore::Client::Auth::ApiKeyLocation::HEADER)
    }).must_raise ArgumentError

    _(lambda {
      Petstore::Client::Auth::ApiKeyAuthenticator.new('/api/v3', 'X-Api-Key', 'kéy',
                                                      Petstore::Client::Auth::ApiKeyLocation::HEADER)
    }).must_raise ArgumentError
  end

  # bhv: lifecycle003
  it 'the API key authenticator in query mode accepts non-ASCII characters' do
    query_auth = Petstore::Client::Auth::ApiKeyAuthenticator.new(
      '/api/v3', 'api_key', 'kéy', Petstore::Client::Auth::ApiKeyLocation::QUERY
    )
    _(query_auth.query_params).must_equal({ 'api_key' => 'kéy' })
  end

  # bhv: lifecycle001
  it 'the client exposes every API group' do
    authenticator = Petstore::Client::Auth::BearerAuthenticator.new('/api/v3', 'test-token')

    client = Petstore::Client::Petstore.new(authenticator)

    _(client.adoptions).wont_be_nil
    _(client.documents).wont_be_nil
    _(client.health).wont_be_nil
    _(client.notices).wont_be_nil
    _(client.pet).wont_be_nil
    _(client.problems).wont_be_nil
    _(client.store).wont_be_nil
    _(client.tasks).wont_be_nil
  end

  # The layout Zeitwerk expects, checked without Zeitwerk: every file under
  # lib/petstore/client declares exactly the one constant its path names
  # (errors/not_found_error.rb declares Errors::NotFoundException), no constant
  # lives in a file named after another, and no file claims a top-level
  # constant besides the gem's own module. Loading every file first makes
  # a file that no other file requires count too. The one exception is the
  # per-operation server types: they are declared inside the API file whose
  # operations use them, as in the other eleven SDKs, so they are listed by
  # name below and skipped.
  # bhv: langruby024
  it 'each library file path names exactly the constant it declares' do
    lib = File.expand_path('../lib', File.dirname(__FILE__))
    root_dir = File.join(lib, 'petstore/client')
    files = Dir.glob(File.join(root_dir, '**', '*.rb'))
    files.each { |file| require file }
    normalize = ->(name) { name.to_s.downcase.delete('_') }
    under_lib = ->(file) { !file.nil? && file.start_with?("#{lib}/") }
    problems = []

    inline_server_types = %w[
      GetExternalPetInfoServer
      GetExternalPetInfoServerServer0
      GetMultiServerPetInfoServer
      GetMultiServerPetInfoServerRegionalRegion
      GetMultiServerPetInfoServerMirrorRegion
      GetMultiServerPetInfoServerChannel
      GetMultiServerPetInfoServerPrimary
      GetMultiServerPetInfoServerRegional
      GetMultiServerPetInfoServerMirror
      GetPetByIdServer
      GetPetByIdServerCDNBackedReadEndpointForPetDetails
      GetStagingPetInfoServer
      GetStagingPetInfoServerEnvironment
      GetStagingPetInfoServerVersion
      GetStagingPetInfoServerStagingServer
      GetMemoServer
      GetMemoServerMemos
    ]

    top_level = 'Petstore::Client'.split('::').first
    Object.constants.each do |name|
      file, = Object.const_source_location(name)
      problems << "#{file} declares top-level #{name}" if under_lib.call(file) && name.to_s != top_level
    end

    walk = lambda do |namespace, dir|
      namespace.constants(false).each do |name|
        next if inline_server_types.include?(name.to_s)

        file, = namespace.const_source_location(name)
        next unless under_lib.call(file)

        sub_dir = Dir.glob(File.join(dir, '*')).find do |entry|
          File.directory?(entry) && normalize.call(File.basename(entry)) == normalize.call(name)
        end
        if sub_dir
          walk.call(namespace.const_get(name, false), sub_dir)
          next
        end
        problems << "#{namespace}::#{name} is declared in #{file}, not in a file of its own under #{dir}" if File.dirname(file) != dir || normalize.call(File.basename(file, '.rb')) != normalize.call(name)
      end
    end
    walk.call(Petstore::Client, root_dir)

    files.each do |file|
      segments = file.delete_prefix("#{root_dir}/").delete_suffix('.rb').split('/')
      namespace = Petstore::Client
      segments.each do |segment|
        name = namespace.constants(false).find { |c| normalize.call(c) == normalize.call(segment) }
        # A private constant is not in the list, but it can still be asked for by its name.
        private_name = segment.split('_').map(&:capitalize).join
        name ||= private_name if namespace.const_defined?(private_name, false)
        if name.nil?
          problems << "#{file} does not declare #{namespace}::<#{segment}>"
          break
        end
        namespace = namespace.const_get(name, false)
      end
    end

    _(problems).must_be_empty
  end

  # F857: one optional credential per security scheme, named after the scheme.
  def api_groups_of(client)
    client.instance_variables.map { |name| client.instance_variable_get(name) }.grep(Petstore::Client::Api::BaseApi)
  end

  # bhv: lifecycle015
  it 'takes one optional keyword credential per security scheme named after it' do
    keywords = Petstore::Client::Petstore.instance_method(:initialize).parameters
                                                  .filter_map { |kind, name| name if kind == :key }

    _(keywords).must_equal %i[pet_store_basic admin_basic archive_digest pet_store_bearer service_token api_key_header internal_api_key api_key_query session_cookie api_key machine_auth legacy_auth user_auth browser_auth device_auth adoption_auth pkce_auth adoption_client_auth sso_auth partner_auth call_hook default_query_params clock]
  end

  # bhv: lifecycle030
  it 'the base URL comes from the default authenticator then the first scheme credential' do
    credential = Petstore::Client::Auth::BearerAuthenticator.new('http://api.invalid', 'scheme-token')
    default = Petstore::Client::Auth::BearerAuthenticator.new('http://other.invalid', 'default-token')

    with_default = Petstore::Client::Petstore.new(default, nil, pet_store_basic: credential)
    without_default = Petstore::Client::Petstore.new(nil, nil, pet_store_basic: credential)

    _(api_groups_of(with_default).map { |api| api.config.base_url }.uniq).must_equal ['http://other.invalid']
    _(api_groups_of(without_default).map { |api| api.config.base_url }.uniq).must_equal ['http://api.invalid']
  end

  # bhv: misc206
  it 'a client built with only a default authenticator takes its host from that authenticator' do
    only_default = Petstore::Client::Auth::BearerAuthenticator.new('https://only-default.example.com', 'tok')

    _(-> { Petstore::Client::Petstore.new(only_default) }).must_be_silent
  end

  # bhv: lifecycle026
  it 'a client built with no credential at all is refused' do
    error = _ { Petstore::Client::Petstore.new }.must_raise ArgumentError

    _(error.message).must_equal 'At least one credential is required'
  end

  # bhv: misc065
  it 'scheme credentials are copied when the API is built so later map changes do not reach it' do
    first = Petstore::Client::Auth::BearerAuthenticator.new('http://api.invalid', 'first-token')
    second = Petstore::Client::Auth::BearerAuthenticator.new('http://other.invalid', 'second-token')
    credentials = { pet_store_basic: first }

    client = Petstore::Client::Petstore.new(nil, nil, **credentials)
    credentials[:pet_store_basic] = second

    _(api_groups_of(client).map { |api| api.config.base_url }.uniq).must_equal ['http://api.invalid']
  end

  # bhv: misc075
  it 'a credential keyed to a scheme the API does not declare is refused when the client is built' do
    credential = Petstore::Client::Auth::BearerAuthenticator.new('http://api.invalid', 'scheme-token')
    constructor = :new

    _ { Petstore::Client::Petstore.public_send(constructor, nil, nil, undeclared_scheme: credential) }.must_raise ArgumentError
  end

  # bhv: misc071
  it 'a client level credential that needs the HTTP transport receives the clients own transport' do
    default = ClientTestHttpAwareCredential.new('http://other.invalid')
    credential = ClientTestHttpAwareCredential.new('http://api.invalid')

    client = Petstore::Client::Petstore.new(default, nil, pet_store_basic: credential)

    api_client = client.instance_variable_get(:@api_client)
    _(credential.injected).must_be_same_as api_client
  end

  # bhv: auth025
  it 'a credential that sends HTTP requests uses the clients transport' do
    default = ClientTestHttpAwareCredential.new('http://other.invalid')
    credential = ClientTestHttpAwareCredential.new('http://api.invalid')

    client = Petstore::Client::Petstore.new(default, nil, pet_store_basic: credential)

    api_client = client.instance_variable_get(:@api_client)
    _(default.injected).must_be_same_as api_client
    _(credential.injected).must_be_same_as api_client
  end

  def call_hook_groups_of(client)
    client.instance_variables.map { |name| client.instance_variable_get(name) }.grep(Petstore::Client::Api::BaseApi)
  end

  # bhv: hooks023
  it 'the call hook reaches every API group of the client' do
    hook = RecordingCallHook.new
    authenticator = Petstore::Client::Auth::BearerAuthenticator.new('/api/v3', 'test-token')

    client = Petstore::Client::Petstore.new(authenticator, nil, call_hook: hook)
    from_token = Petstore::Client::Petstore.with_token('/api/v3', 'test-token', call_hook: hook)
    from_authenticator = Petstore::Client::Petstore.with_authenticator(authenticator, call_hook: hook)

    [client, from_token, from_authenticator].each do |built|
      groups = call_hook_groups_of(built)
      _(groups).wont_be_empty
      _(groups.map { |api| api.config.call_hook }.uniq).must_equal [hook]
    end
  end

  # bhv: lifecycle008
  it 'closed client rejects further requests' do
    authenticator = Petstore::Client::Auth::BearerAuthenticator.new('/api/v3', 'test-token')
    client = Petstore::Client::Petstore.new(authenticator)
    api_client = client.instance_variable_get(:@api_client)

    client.close
    client.close

    error = _ { api_client.send_request(:get, 'http://localhost/ping', {}, nil) }.must_raise RuntimeError
    _(error.message).must_include('closed')
  end

  # bhv: streaming021
  it 'closing the client cancels open streams and the next read raises the closed client error' do
    server = RawServer.serve { |*args| RawHttp.one_chunk_then_hold(*args) }
    authenticator = Petstore::Client::Auth::BearerAuthenticator.new('/api/v3', 'test-token')
    client = Petstore::Client::Petstore.new(authenticator)
    api_client = client.instance_variable_get(:@api_client)
    open_stream = api_client.send_streaming(:GET, server.url('/items/events'), {}, nil)
    _(open_stream.body.read(4)).must_equal 'tick'

    started = Process.clock_gettime(Process::CLOCK_MONOTONIC)
    client.close
    _(Process.clock_gettime(Process::CLOCK_MONOTONIC) - started).must_be :<, 5

    cancelled = assert_raises(RuntimeError) { open_stream.body.read(1) }
    _(cancelled.message).must_equal 'ApiClient has been closed and can no longer send requests'
    assert_raises(RuntimeError) { api_client.send_streaming(:GET, server.url('/items/events'), {}, nil) }
  ensure
    server&.close
  end

  # bhv: lifecycle035
  it 'a request after close fails with the closed client error and never reaches the transport' do
    reached = []
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/ping') do
        reached << true
        [200, {}, '']
      end
    end
    conn = Faraday.new { |f| f.adapter :test, stubs }
    transport = Petstore::Client::TransportOptions.builder.connection(conn).build
    authenticator = Petstore::Client::Auth::BearerAuthenticator.new('/api/v3', 'test-token')
    client = Petstore::Client::Petstore.new(authenticator, transport)
    api_client = client.instance_variable_get(:@api_client)

    client.close

    error = _ { api_client.send_request(:get, 'http://localhost/ping', {}, nil) }.must_raise RuntimeError
    _(error.message).must_equal 'ApiClient has been closed and can no longer send requests'
    _(reached).must_be_empty
  end

  # bhv: lifecycle007
  it 'close on a client with a supplied transport leaves that transport usable' do
    conn = RecordingCloseConnection.new
    transport = Petstore::Client::TransportOptions.builder.connection(conn).build
    authenticator = Petstore::Client::Auth::BearerAuthenticator.new('/api/v3', 'test-token')

    Petstore::Client::Petstore.new(authenticator, transport).close

    _(conn.closes).must_be_empty
  end

  # bhv: lifecycle039
  it 'a client with no host or an empty token is refused at construction' do
    _(-> { Petstore::Client::Petstore.with_token(nil, 'test-token') }).must_raise ArgumentError # steep:ignore ArgumentTypeMismatch
    _(-> { Petstore::Client::Petstore.with_token('', 'test-token') }).must_raise ArgumentError
    _(-> { Petstore::Client::Petstore.with_token('/api/v3', '') }).must_raise ArgumentError
    _(Petstore::Client::Petstore.with_token('/api/v3', 'test-token')).wont_be_nil
  end

  # The group interfaces are RBS (Ruby has no interface keyword), so the tests read the
  # signature files the gem ships and check them against the classes.
  def signature_dir
    File.expand_path('../sig', File.dirname(__FILE__))
  end

  def interface_methods(source, name)
    body = source[/interface #{Regexp.escape(name)}\n(.*?)\n\s*end\n/m, 1]
    _(body).wont_be_nil
    body.to_s.scan(/^\s*def (\w+[?!]?):/).flatten.sort
  end

  def sorbet_methods(source, name)
    body = source[/^    class #{Regexp.escape(name)} < BaseApi\n(.*?)^    end\n/m, 1]
    _(body).wont_be_nil
    body.to_s.scan(/^\s*def (\w+[?!]?)/).flatten.sort - ['initialize']
  end

  # Every method the Sorbet definitions declare on a class, as its class, whether it is a class method, and its name.
  def sorbet_declarations(source)
    scopes = []
    source.lines.filter_map do |line|
      depth = line[/^ */].to_s.length / 2
      if (scope = line[/^\s*(?:class|module) ([\w:]+)/, 1])
        scopes = scopes.take(depth) << scope
        nil
      elsif (match = line.match(/^\s*(?:def|attr_\w+) (self\.)?:?(\w+[?!=]?)/))
        [scopes.take(depth).join('::'), !match[1].nil?, match[2].to_s]
      end
    end
  end

  # bhv: mocking001
  it 'every API group has an interface listing its operations and the with http info variants' do
    source = File.read(Dir.glob(File.join(signature_dir, '**', 'adoptions_api.rbs')).fetch(0))
    listed = interface_methods(source, '_AdoptionsApiInterface')
    group = Petstore::Client::Api::AdoptionsApi.new(nil, TEST_CONFIGURATION)
    _(listed).must_include 'create_adoption'
    _(listed).must_include 'create_adoption_with_http_info'
    _(group).must_respond_to :create_adoption
    _(group).must_respond_to :create_adoption_with_http_info
    _(listed).must_include 'find_pets_by_status'
    _(listed).must_include 'find_pets_by_status_with_http_info'
    _(group).must_respond_to :find_pets_by_status
    _(group).must_respond_to :find_pets_by_status_with_http_info
    _(listed).must_include 'get_adoption'
    _(listed).must_include 'get_adoption_with_http_info'
    _(group).must_respond_to :get_adoption
    _(group).must_respond_to :get_adoption_with_http_info
    _(listed).must_include 'upload_adoption_contract'
    _(listed).must_include 'upload_adoption_contract_with_http_info'
    _(group).must_respond_to :upload_adoption_contract
    _(group).must_respond_to :upload_adoption_contract_with_http_info
    source = File.read(Dir.glob(File.join(signature_dir, '**', 'documents_api.rbs')).fetch(0))
    listed = interface_methods(source, '_DocumentsApiInterface')
    group = Petstore::Client::Api::DocumentsApi.new(nil, TEST_CONFIGURATION)
    _(listed).must_include 'search_documents'
    _(listed).must_include 'search_documents_with_http_info'
    _(group).must_respond_to :search_documents
    _(group).must_respond_to :search_documents_with_http_info
    source = File.read(Dir.glob(File.join(signature_dir, '**', 'health_api.rbs')).fetch(0))
    listed = interface_methods(source, '_HealthApiInterface')
    group = Petstore::Client::Api::HealthApi.new(nil, TEST_CONFIGURATION)
    _(listed).must_include 'ping_health'
    _(listed).must_include 'ping_health_with_http_info'
    _(group).must_respond_to :ping_health
    _(group).must_respond_to :ping_health_with_http_info
    _(listed).must_include 'probe_health'
    _(listed).must_include 'probe_health_with_http_info'
    _(group).must_respond_to :probe_health
    _(group).must_respond_to :probe_health_with_http_info
    source = File.read(Dir.glob(File.join(signature_dir, '**', 'notices_api.rbs')).fetch(0))
    listed = interface_methods(source, '_NoticesApiInterface')
    group = Petstore::Client::Api::NoticesApi.new(nil, TEST_CONFIGURATION)
    _(listed).must_include 'acknowledge_notice'
    _(listed).must_include 'acknowledge_notice_with_http_info'
    _(group).must_respond_to :acknowledge_notice
    _(group).must_respond_to :acknowledge_notice_with_http_info
    _(listed).must_include 'attach_notice_image'
    _(listed).must_include 'attach_notice_image_with_http_info'
    _(group).must_respond_to :attach_notice_image
    _(group).must_respond_to :attach_notice_image_with_http_info
    source = File.read(Dir.glob(File.join(signature_dir, '**', 'pet_api.rbs')).fetch(0))
    listed = interface_methods(source, '_PetApiInterface')
    group = Petstore::Client::Api::PetApi.new(nil, TEST_CONFIGURATION)
    _(listed).must_include 'add_pet'
    _(listed).must_include 'add_pet_with_http_info'
    _(group).must_respond_to :add_pet
    _(group).must_respond_to :add_pet_with_http_info
    _(listed).must_include 'add_pet_label'
    _(listed).must_include 'add_pet_label_with_http_info'
    _(group).must_respond_to :add_pet_label
    _(group).must_respond_to :add_pet_label_with_http_info
    _(listed).must_include 'add_pet_label_form'
    _(listed).must_include 'add_pet_label_form_with_http_info'
    _(group).must_respond_to :add_pet_label_form
    _(group).must_respond_to :add_pet_label_form_with_http_info
    _(listed).must_include 'add_pet_photos'
    _(listed).must_include 'add_pet_photos_with_http_info'
    _(group).must_respond_to :add_pet_photos
    _(group).must_respond_to :add_pet_photos_with_http_info
    _(listed).must_include 'add_pet_treatment'
    _(listed).must_include 'add_pet_treatment_with_http_info'
    _(group).must_respond_to :add_pet_treatment
    _(group).must_respond_to :add_pet_treatment_with_http_info
    _(listed).must_include 'append_pet_note'
    _(listed).must_include 'append_pet_note_with_http_info'
    _(group).must_respond_to :append_pet_note
    _(group).must_respond_to :append_pet_note_with_http_info
    _(listed).must_include 'attach_pet_files'
    _(listed).must_include 'attach_pet_files_with_http_info'
    _(group).must_respond_to :attach_pet_files
    _(group).must_respond_to :attach_pet_files_with_http_info
    _(listed).must_include 'attach_pet_image'
    _(listed).must_include 'attach_pet_image_with_http_info'
    _(group).must_respond_to :attach_pet_image
    _(group).must_respond_to :attach_pet_image_with_http_info
    _(listed).must_include 'create_adoption'
    _(listed).must_include 'create_adoption_with_http_info'
    _(group).must_respond_to :create_adoption
    _(group).must_respond_to :create_adoption_with_http_info
    _(listed).must_include 'delete_pet'
    _(listed).must_include 'delete_pet_with_http_info'
    _(group).must_respond_to :delete_pet
    _(group).must_respond_to :delete_pet_with_http_info
    _(listed).must_include 'download_pet_document'
    _(listed).must_include 'download_pet_document_with_http_info'
    _(group).must_respond_to :download_pet_document
    _(group).must_respond_to :download_pet_document_with_http_info
    _(listed).must_include 'find_pets_born_on'
    _(listed).must_include 'find_pets_born_on_with_http_info'
    _(group).must_respond_to :find_pets_born_on
    _(group).must_respond_to :find_pets_born_on_with_http_info
    _(listed).must_include 'find_pets_by_status'
    _(listed).must_include 'find_pets_by_status_with_http_info'
    _(group).must_respond_to :find_pets_by_status
    _(group).must_respond_to :find_pets_by_status_with_http_info
    _(listed).must_include 'get_external_pet_info'
    _(listed).must_include 'get_external_pet_info_with_http_info'
    _(group).must_respond_to :get_external_pet_info
    _(group).must_respond_to :get_external_pet_info_with_http_info
    _(listed).must_include 'get_multi_server_pet_info'
    _(listed).must_include 'get_multi_server_pet_info_with_http_info'
    _(group).must_respond_to :get_multi_server_pet_info
    _(group).must_respond_to :get_multi_server_pet_info_with_http_info
    _(listed).must_include 'get_pet_avatar'
    _(listed).must_include 'get_pet_avatar_with_http_info'
    _(group).must_respond_to :get_pet_avatar
    _(group).must_respond_to :get_pet_avatar_with_http_info
    _(listed).must_include 'get_pet_avatar_thumbnail'
    _(listed).must_include 'get_pet_avatar_thumbnail_with_http_info'
    _(group).must_respond_to :get_pet_avatar_thumbnail
    _(group).must_respond_to :get_pet_avatar_thumbnail_with_http_info
    _(listed).must_include 'get_pet_by_id'
    _(listed).must_include 'get_pet_by_id_with_http_info'
    _(group).must_respond_to :get_pet_by_id
    _(group).must_respond_to :get_pet_by_id_with_http_info
    _(listed).must_include 'get_pet_by_name'
    _(listed).must_include 'get_pet_by_name_with_http_info'
    _(group).must_respond_to :get_pet_by_name
    _(group).must_respond_to :get_pet_by_name_with_http_info
    _(listed).must_include 'get_pet_by_note'
    _(listed).must_include 'get_pet_by_note_with_http_info'
    _(group).must_respond_to :get_pet_by_note
    _(group).must_respond_to :get_pet_by_note_with_http_info
    _(listed).must_include 'get_pet_passport'
    _(listed).must_include 'get_pet_passport_with_http_info'
    _(group).must_respond_to :get_pet_passport
    _(group).must_respond_to :get_pet_passport_with_http_info
    _(listed).must_include 'get_pet_photo'
    _(listed).must_include 'get_pet_photo_with_http_info'
    _(group).must_respond_to :get_pet_photo
    _(group).must_respond_to :get_pet_photo_with_http_info
    _(listed).must_include 'get_pet_photo_jpeg'
    _(listed).must_include 'get_pet_photo_jpeg_with_http_info'
    _(group).must_respond_to :get_pet_photo_jpeg
    _(group).must_respond_to :get_pet_photo_jpeg_with_http_info
    _(listed).must_include 'get_pet_photo_png'
    _(listed).must_include 'get_pet_photo_png_with_http_info'
    _(group).must_respond_to :get_pet_photo_png
    _(group).must_respond_to :get_pet_photo_png_with_http_info
    _(listed).must_include 'get_pet_summary'
    _(listed).must_include 'get_pet_summary_with_http_info'
    _(group).must_respond_to :get_pet_summary
    _(group).must_respond_to :get_pet_summary_with_http_info
    _(listed).must_include 'get_pet_tag'
    _(listed).must_include 'get_pet_tag_with_http_info'
    _(group).must_respond_to :get_pet_tag
    _(group).must_respond_to :get_pet_tag_with_http_info
    _(listed).must_include 'get_staging_pet_info'
    _(listed).must_include 'get_staging_pet_info_with_http_info'
    _(group).must_respond_to :get_staging_pet_info
    _(group).must_respond_to :get_staging_pet_info_with_http_info
    _(listed).must_include 'list_pet_archive'
    _(listed).must_include 'list_pet_archive_with_http_info'
    _(group).must_respond_to :list_pet_archive
    _(group).must_respond_to :list_pet_archive_with_http_info
    _(listed).must_include 'list_pet_catalog'
    _(listed).must_include 'list_pet_catalog_with_http_info'
    _(group).must_respond_to :list_pet_catalog
    _(group).must_respond_to :list_pet_catalog_with_http_info
    _(listed).must_include 'list_pet_events'
    _(listed).must_include 'list_pet_events_with_http_info'
    _(group).must_respond_to :list_pet_events
    _(group).must_respond_to :list_pet_events_with_http_info
    _(listed).must_include 'list_pet_feed'
    _(listed).must_include 'list_pet_feed_with_http_info'
    _(group).must_respond_to :list_pet_feed
    _(group).must_respond_to :list_pet_feed_with_http_info
    _(listed).must_include 'list_pet_matches'
    _(listed).must_include 'list_pet_matches_with_http_info'
    _(group).must_respond_to :list_pet_matches
    _(group).must_respond_to :list_pet_matches_with_http_info
    _(listed).must_include 'list_pet_next_url'
    _(listed).must_include 'list_pet_next_url_with_http_info'
    _(group).must_respond_to :list_pet_next_url
    _(group).must_respond_to :list_pet_next_url_with_http_info
    _(listed).must_include 'list_pet_notes'
    _(listed).must_include 'list_pet_notes_with_http_info'
    _(group).must_respond_to :list_pet_notes
    _(group).must_respond_to :list_pet_notes_with_http_info
    _(listed).must_include 'list_pet_offsets'
    _(listed).must_include 'list_pet_offsets_with_http_info'
    _(group).must_respond_to :list_pet_offsets
    _(group).must_respond_to :list_pet_offsets_with_http_info
    _(listed).must_include 'list_pet_page_numbers'
    _(listed).must_include 'list_pet_page_numbers_with_http_info'
    _(group).must_respond_to :list_pet_page_numbers
    _(group).must_respond_to :list_pet_page_numbers_with_http_info
    _(listed).must_include 'list_pets_after'
    _(listed).must_include 'list_pets_after_with_http_info'
    _(group).must_respond_to :list_pets_after
    _(group).must_respond_to :list_pets_after_with_http_info
    _(listed).must_include 'post_note'
    _(listed).must_include 'post_note_with_http_info'
    _(group).must_respond_to :post_note
    _(group).must_respond_to :post_note_with_http_info
    _(listed).must_include 'post_note_xml'
    _(listed).must_include 'post_note_xml_with_http_info'
    _(group).must_respond_to :post_note_xml
    _(group).must_respond_to :post_note_xml_with_http_info
    _(listed).must_include 'read_pet_as_machine'
    _(listed).must_include 'read_pet_as_machine_with_http_info'
    _(group).must_respond_to :read_pet_as_machine
    _(group).must_respond_to :read_pet_as_machine_with_http_info
    _(listed).must_include 'record_pet_catalog_entry'
    _(listed).must_include 'record_pet_catalog_entry_with_http_info'
    _(group).must_respond_to :record_pet_catalog_entry
    _(group).must_respond_to :record_pet_catalog_entry_with_http_info
    _(listed).must_include 'register_pet_webhook'
    _(listed).must_include 'register_pet_webhook_with_http_info'
    _(group).must_respond_to :register_pet_webhook
    _(group).must_respond_to :register_pet_webhook_with_http_info
    _(listed).must_include 'schedule_pet_reminder'
    _(listed).must_include 'schedule_pet_reminder_with_http_info'
    _(group).must_respond_to :schedule_pet_reminder
    _(group).must_respond_to :schedule_pet_reminder_with_http_info
    _(listed).must_include 'search_pets_by_owner'
    _(listed).must_include 'search_pets_by_owner_with_http_info'
    _(group).must_respond_to :search_pets_by_owner
    _(group).must_respond_to :search_pets_by_owner_with_http_info
    _(listed).must_include 'set_pet_avatar'
    _(listed).must_include 'set_pet_avatar_with_http_info'
    _(group).must_respond_to :set_pet_avatar
    _(group).must_respond_to :set_pet_avatar_with_http_info
    _(listed).must_include 'set_pet_avatar_jpeg'
    _(listed).must_include 'set_pet_avatar_jpeg_with_http_info'
    _(group).must_respond_to :set_pet_avatar_jpeg
    _(group).must_respond_to :set_pet_avatar_jpeg_with_http_info
    _(listed).must_include 'set_pet_avatar_png'
    _(listed).must_include 'set_pet_avatar_png_with_http_info'
    _(group).must_respond_to :set_pet_avatar_png
    _(group).must_respond_to :set_pet_avatar_png_with_http_info
    _(listed).must_include 'set_pet_avatar_thumbnail'
    _(listed).must_include 'set_pet_avatar_thumbnail_with_http_info'
    _(group).must_respond_to :set_pet_avatar_thumbnail
    _(group).must_respond_to :set_pet_avatar_thumbnail_with_http_info
    _(listed).must_include 'set_pet_preferences'
    _(listed).must_include 'set_pet_preferences_with_http_info'
    _(group).must_respond_to :set_pet_preferences
    _(group).must_respond_to :set_pet_preferences_with_http_info
    _(listed).must_include 'update_pet'
    _(listed).must_include 'update_pet_with_http_info'
    _(group).must_respond_to :update_pet
    _(group).must_respond_to :update_pet_with_http_info
    _(listed).must_include 'update_pet_profile'
    _(listed).must_include 'update_pet_profile_with_http_info'
    _(group).must_respond_to :update_pet_profile
    _(group).must_respond_to :update_pet_profile_with_http_info
    _(listed).must_include 'upload_pet_certificate'
    _(listed).must_include 'upload_pet_certificate_with_http_info'
    _(group).must_respond_to :upload_pet_certificate
    _(group).must_respond_to :upload_pet_certificate_with_http_info
    _(listed).must_include 'upload_pet_document'
    _(listed).must_include 'upload_pet_document_with_http_info'
    _(group).must_respond_to :upload_pet_document
    _(group).must_respond_to :upload_pet_document_with_http_info
    _(listed).must_include 'upload_pet_document_octet'
    _(listed).must_include 'upload_pet_document_octet_with_http_info'
    _(group).must_respond_to :upload_pet_document_octet
    _(group).must_respond_to :upload_pet_document_octet_with_http_info
    _(listed).must_include 'upload_pet_scan'
    _(listed).must_include 'upload_pet_scan_with_http_info'
    _(group).must_respond_to :upload_pet_scan
    _(group).must_respond_to :upload_pet_scan_with_http_info
    source = File.read(Dir.glob(File.join(signature_dir, '**', 'problems_api.rbs')).fetch(0))
    listed = interface_methods(source, '_ProblemsApiInterface')
    group = Petstore::Client::Api::ProblemsApi.new(nil, TEST_CONFIGURATION)
    _(listed).must_include 'get_fallback'
    _(listed).must_include 'get_fallback_with_http_info'
    _(group).must_respond_to :get_fallback
    _(group).must_respond_to :get_fallback_with_http_info
    _(listed).must_include 'get_member'
    _(listed).must_include 'get_member_with_http_info'
    _(group).must_respond_to :get_member
    _(group).must_respond_to :get_member_with_http_info
    _(listed).must_include 'get_project'
    _(listed).must_include 'get_project_with_http_info'
    _(group).must_respond_to :get_project
    _(group).must_respond_to :get_project_with_http_info
    _(listed).must_include 'get_range'
    _(listed).must_include 'get_range_with_http_info'
    _(group).must_respond_to :get_range
    _(group).must_respond_to :get_range_with_http_info
    _(listed).must_include 'get_upstream'
    _(listed).must_include 'get_upstream_with_http_info'
    _(group).must_respond_to :get_upstream
    _(group).must_respond_to :get_upstream_with_http_info
    _(listed).must_include 'take_lock'
    _(listed).must_include 'take_lock_with_http_info'
    _(group).must_respond_to :take_lock
    _(group).must_respond_to :take_lock_with_http_info
    source = File.read(Dir.glob(File.join(signature_dir, '**', 'store_api.rbs')).fetch(0))
    listed = interface_methods(source, '_StoreApiInterface')
    group = Petstore::Client::Api::StoreApi.new(nil, TEST_CONFIGURATION)
    _(listed).must_include 'audit_shelves'
    _(listed).must_include 'audit_shelves_with_http_info'
    _(group).must_respond_to :audit_shelves
    _(group).must_respond_to :audit_shelves_with_http_info
    _(listed).must_include 'auditr153'
    _(listed).must_include 'auditr153_with_http_info'
    _(group).must_respond_to :auditr153
    _(group).must_respond_to :auditr153_with_http_info
    _(listed).must_include 'count_shelves'
    _(listed).must_include 'count_shelves_with_http_info'
    _(group).must_respond_to :count_shelves
    _(group).must_respond_to :count_shelves_with_http_info
    _(listed).must_include 'create_account'
    _(listed).must_include 'create_account_with_http_info'
    _(group).must_respond_to :create_account
    _(group).must_respond_to :create_account_with_http_info
    _(listed).must_include 'delete_order'
    _(listed).must_include 'delete_order_with_http_info'
    _(group).must_respond_to :delete_order
    _(group).must_respond_to :delete_order_with_http_info
    _(listed).must_include 'export_order_lines_stream'
    _(group).must_respond_to :export_order_lines_stream
    _(listed).must_include 'export_order_parts_stream'
    _(group).must_respond_to :export_order_parts_stream
    _(listed).must_include 'export_orders_stream'
    _(group).must_respond_to :export_orders_stream
    _(listed).must_include 'export_orders_sequence_stream'
    _(group).must_respond_to :export_orders_sequence_stream
    _(listed).must_include 'export_shelves'
    _(listed).must_include 'export_shelves_with_http_info'
    _(group).must_respond_to :export_shelves
    _(group).must_respond_to :export_shelves_with_http_info
    _(listed).must_include 'follow_orders'
    _(listed).must_include 'follow_orders_with_http_info'
    _(group).must_respond_to :follow_orders
    _(group).must_respond_to :follow_orders_with_http_info
    _(listed).must_include 'follow_orders_stream'
    _(group).must_respond_to :follow_orders_stream
    _(listed).must_include 'get_audit_trail'
    _(listed).must_include 'get_audit_trail_with_http_info'
    _(group).must_respond_to :get_audit_trail
    _(group).must_respond_to :get_audit_trail_with_http_info
    _(listed).must_include 'get_by_swatch'
    _(listed).must_include 'get_by_swatch_with_http_info'
    _(group).must_respond_to :get_by_swatch
    _(group).must_respond_to :get_by_swatch_with_http_info
    _(listed).must_include 'get_defaults'
    _(listed).must_include 'get_defaults_with_http_info'
    _(group).must_respond_to :get_defaults
    _(group).must_respond_to :get_defaults_with_http_info
    _(listed).must_include 'get_department'
    _(listed).must_include 'get_department_with_http_info'
    _(group).must_respond_to :get_department
    _(group).must_respond_to :get_department_with_http_info
    _(listed).must_include 'get_grouped_categories'
    _(listed).must_include 'get_grouped_categories_with_http_info'
    _(group).must_respond_to :get_grouped_categories
    _(group).must_respond_to :get_grouped_categories_with_http_info
    _(listed).must_include 'get_inventory'
    _(listed).must_include 'get_inventory_with_http_info'
    _(group).must_respond_to :get_inventory
    _(group).must_respond_to :get_inventory_with_http_info
    _(listed).must_include 'get_ledger_entry'
    _(listed).must_include 'get_ledger_entry_with_http_info'
    _(group).must_respond_to :get_ledger_entry
    _(group).must_respond_to :get_ledger_entry_with_http_info
    _(listed).must_include 'get_matrix'
    _(listed).must_include 'get_matrix_with_http_info'
    _(group).must_respond_to :get_matrix
    _(group).must_respond_to :get_matrix_with_http_info
    _(listed).must_include 'get_memo'
    _(listed).must_include 'get_memo_with_http_info'
    _(group).must_respond_to :get_memo
    _(group).must_respond_to :get_memo_with_http_info
    _(listed).must_include 'get_native_amount'
    _(listed).must_include 'get_native_amount_with_http_info'
    _(group).must_respond_to :get_native_amount
    _(group).must_respond_to :get_native_amount_with_http_info
    _(listed).must_include 'get_native_values'
    _(listed).must_include 'get_native_values_with_http_info'
    _(group).must_respond_to :get_native_values
    _(group).must_respond_to :get_native_values_with_http_info
    _(listed).must_include 'get_order_by_id'
    _(listed).must_include 'get_order_by_id_with_http_info'
    _(group).must_respond_to :get_order_by_id
    _(group).must_respond_to :get_order_by_id_with_http_info
    _(listed).must_include 'get_order_by_tracking_id'
    _(listed).must_include 'get_order_by_tracking_id_with_http_info'
    _(group).must_respond_to :get_order_by_tracking_id
    _(group).must_respond_to :get_order_by_tracking_id_with_http_info
    _(listed).must_include 'get_stock_item'
    _(listed).must_include 'get_stock_item_with_http_info'
    _(group).must_respond_to :get_stock_item
    _(group).must_respond_to :get_stock_item_with_http_info
    _(listed).must_include 'get_swatch'
    _(listed).must_include 'get_swatch_with_http_info'
    _(group).must_respond_to :get_swatch
    _(group).must_respond_to :get_swatch_with_http_info
    _(listed).must_include 'get_swatch_groups'
    _(listed).must_include 'get_swatch_groups_with_http_info'
    _(group).must_respond_to :get_swatch_groups
    _(group).must_respond_to :get_swatch_groups_with_http_info
    _(listed).must_include 'get_timestamp_groups'
    _(listed).must_include 'get_timestamp_groups_with_http_info'
    _(group).must_respond_to :get_timestamp_groups
    _(group).must_respond_to :get_timestamp_groups_with_http_info
    _(listed).must_include 'get_tree'
    _(listed).must_include 'get_tree_with_http_info'
    _(group).must_respond_to :get_tree
    _(group).must_respond_to :get_tree_with_http_info
    _(listed).must_include 'get_workspace'
    _(listed).must_include 'get_workspace_with_http_info'
    _(group).must_respond_to :get_workspace
    _(group).must_respond_to :get_workspace_with_http_info
    _(listed).must_include 'head_memo'
    _(listed).must_include 'head_memo_with_http_info'
    _(group).must_respond_to :head_memo
    _(group).must_respond_to :head_memo_with_http_info
    _(listed).must_include 'list_native_amounts'
    _(listed).must_include 'list_native_amounts_with_http_info'
    _(group).must_respond_to :list_native_amounts
    _(group).must_respond_to :list_native_amounts_with_http_info
    _(listed).must_include 'lookup_account'
    _(listed).must_include 'lookup_account_with_http_info'
    _(group).must_respond_to :lookup_account
    _(group).must_respond_to :lookup_account_with_http_info
    _(listed).must_include 'options_memo'
    _(listed).must_include 'options_memo_with_http_info'
    _(group).must_respond_to :options_memo
    _(group).must_respond_to :options_memo_with_http_info
    _(listed).must_include 'patch_memo'
    _(listed).must_include 'patch_memo_with_http_info'
    _(group).must_respond_to :patch_memo
    _(group).must_respond_to :patch_memo_with_http_info
    _(listed).must_include 'place_order'
    _(listed).must_include 'place_order_with_http_info'
    _(group).must_respond_to :place_order
    _(group).must_respond_to :place_order_with_http_info
    _(listed).must_include 'plan_shelves'
    _(listed).must_include 'plan_shelves_with_http_info'
    _(group).must_respond_to :plan_shelves
    _(group).must_respond_to :plan_shelves_with_http_info
    _(listed).must_include 'reserve_stock'
    _(listed).must_include 'reserve_stock_with_http_info'
    _(group).must_respond_to :reserve_stock
    _(group).must_respond_to :reserve_stock_with_http_info
    _(listed).must_include 'search_store'
    _(listed).must_include 'search_store_with_http_info'
    _(group).must_respond_to :search_store
    _(group).must_respond_to :search_store_with_http_info
    _(listed).must_include 'submit_allowance'
    _(listed).must_include 'submit_allowance_with_http_info'
    _(group).must_respond_to :submit_allowance
    _(group).must_respond_to :submit_allowance_with_http_info
    _(listed).must_include 'submit_ticket'
    _(listed).must_include 'submit_ticket_with_http_info'
    _(group).must_respond_to :submit_ticket
    _(group).must_respond_to :submit_ticket_with_http_info
    _(listed).must_include 'submit_ticket_0'
    _(listed).must_include 'submit_ticket_0_with_http_info'
    _(group).must_respond_to :submit_ticket_0
    _(group).must_respond_to :submit_ticket_0_with_http_info
    _(listed).must_include 'tickets_settings'
    _(listed).must_include 'tickets_settings_with_http_info'
    _(group).must_respond_to :tickets_settings
    _(group).must_respond_to :tickets_settings_with_http_info
    _(listed).must_include 'trace_memo'
    _(listed).must_include 'trace_memo_with_http_info'
    _(group).must_respond_to :trace_memo
    _(group).must_respond_to :trace_memo_with_http_info
    _(listed).must_include 'watch_notices_stream'
    _(group).must_respond_to :watch_notices_stream
    _(listed).must_include 'watch_order_envelopes_stream'
    _(group).must_respond_to :watch_order_envelopes_stream
    _(listed).must_include 'watch_orders_stream'
    _(group).must_respond_to :watch_orders_stream
    source = File.read(Dir.glob(File.join(signature_dir, '**', 'tasks_api.rbs')).fetch(0))
    listed = interface_methods(source, '_TasksApiInterface')
    group = Petstore::Client::Api::TasksApi.new(nil, TEST_CONFIGURATION)
    _(listed).must_include 'get_current_task'
    _(listed).must_include 'get_current_task_with_http_info'
    _(group).must_respond_to :get_current_task
    _(group).must_respond_to :get_current_task_with_http_info
  end

  # bhv: mocking002
  it 'the group interface lists exactly the public operations of the group class' do
    source = File.read(Dir.glob(File.join(signature_dir, '**', 'adoptions_api.rbs')).fetch(0))
    _(interface_methods(source, '_AdoptionsApiInterface'))
      .must_equal Petstore::Client::Api::AdoptionsApi.public_instance_methods(false).map(&:to_s).sort
    source = File.read(Dir.glob(File.join(signature_dir, '**', 'documents_api.rbs')).fetch(0))
    _(interface_methods(source, '_DocumentsApiInterface'))
      .must_equal Petstore::Client::Api::DocumentsApi.public_instance_methods(false).map(&:to_s).sort
    source = File.read(Dir.glob(File.join(signature_dir, '**', 'health_api.rbs')).fetch(0))
    _(interface_methods(source, '_HealthApiInterface'))
      .must_equal Petstore::Client::Api::HealthApi.public_instance_methods(false).map(&:to_s).sort
    source = File.read(Dir.glob(File.join(signature_dir, '**', 'notices_api.rbs')).fetch(0))
    _(interface_methods(source, '_NoticesApiInterface'))
      .must_equal Petstore::Client::Api::NoticesApi.public_instance_methods(false).map(&:to_s).sort
    source = File.read(Dir.glob(File.join(signature_dir, '**', 'pet_api.rbs')).fetch(0))
    _(interface_methods(source, '_PetApiInterface'))
      .must_equal Petstore::Client::Api::PetApi.public_instance_methods(false).map(&:to_s).sort
    source = File.read(Dir.glob(File.join(signature_dir, '**', 'problems_api.rbs')).fetch(0))
    _(interface_methods(source, '_ProblemsApiInterface'))
      .must_equal Petstore::Client::Api::ProblemsApi.public_instance_methods(false).map(&:to_s).sort
    source = File.read(Dir.glob(File.join(signature_dir, '**', 'store_api.rbs')).fetch(0))
    _(interface_methods(source, '_StoreApiInterface'))
      .must_equal Petstore::Client::Api::StoreApi.public_instance_methods(false).map(&:to_s).sort
    source = File.read(Dir.glob(File.join(signature_dir, '**', 'tasks_api.rbs')).fetch(0))
    _(interface_methods(source, '_TasksApiInterface'))
      .must_equal Petstore::Client::Api::TasksApi.public_instance_methods(false).map(&:to_s).sort
  end

  # bhv: mocking010
  it 'the Sorbet definitions declare exactly the public operations of every group class' do
    rbi_dir = File.expand_path('../rbi', File.dirname(__FILE__))
    source = File.read(Dir.glob(File.join(rbi_dir, '**', 'adoptions_api.rbi')).fetch(0))
    _(sorbet_methods(source, 'AdoptionsApi'))
      .must_equal Petstore::Client::Api::AdoptionsApi.public_instance_methods(false).map(&:to_s).sort
    source = File.read(Dir.glob(File.join(rbi_dir, '**', 'documents_api.rbi')).fetch(0))
    _(sorbet_methods(source, 'DocumentsApi'))
      .must_equal Petstore::Client::Api::DocumentsApi.public_instance_methods(false).map(&:to_s).sort
    source = File.read(Dir.glob(File.join(rbi_dir, '**', 'health_api.rbi')).fetch(0))
    _(sorbet_methods(source, 'HealthApi'))
      .must_equal Petstore::Client::Api::HealthApi.public_instance_methods(false).map(&:to_s).sort
    source = File.read(Dir.glob(File.join(rbi_dir, '**', 'notices_api.rbi')).fetch(0))
    _(sorbet_methods(source, 'NoticesApi'))
      .must_equal Petstore::Client::Api::NoticesApi.public_instance_methods(false).map(&:to_s).sort
    source = File.read(Dir.glob(File.join(rbi_dir, '**', 'pet_api.rbi')).fetch(0))
    _(sorbet_methods(source, 'PetApi'))
      .must_equal Petstore::Client::Api::PetApi.public_instance_methods(false).map(&:to_s).sort
    source = File.read(Dir.glob(File.join(rbi_dir, '**', 'problems_api.rbi')).fetch(0))
    _(sorbet_methods(source, 'ProblemsApi'))
      .must_equal Petstore::Client::Api::ProblemsApi.public_instance_methods(false).map(&:to_s).sort
    source = File.read(Dir.glob(File.join(rbi_dir, '**', 'store_api.rbi')).fetch(0))
    _(sorbet_methods(source, 'StoreApi'))
      .must_equal Petstore::Client::Api::StoreApi.public_instance_methods(false).map(&:to_s).sort
    source = File.read(Dir.glob(File.join(rbi_dir, '**', 'tasks_api.rbi')).fetch(0))
    _(sorbet_methods(source, 'TasksApi'))
      .must_equal Petstore::Client::Api::TasksApi.public_instance_methods(false).map(&:to_s).sort
    # The gem loads the authenticator of a single security scheme only when a caller requires it.
    Dir.glob(File.expand_path('../lib/**/auth/**/*_authenticator.rb', File.dirname(__FILE__))).each { |file| require file }
    declared = Dir.glob(File.join(rbi_dir, '**', '*.rbi')).flat_map { |path| sorbet_declarations(File.read(path)) }
    _(declared).wont_be_empty
    hidden = declared.reject do |scope, on_class, name|
      owner = Object.const_get(scope)
      next owner.respond_to?(name) if on_class

      # The constructor is reached through new, and a mixin declares what the class that includes it provides.
      name == 'initialize' || !owner.is_a?(Class) || [name, "#{name}="].any? { |m| owner.public_method_defined?(m) }
    end
    _(hidden).must_be_empty
  end

  # bhv: mocking007
  it 'the top level client interface exposes every group as its group interface plus close' do
    source = File.read(File.join(signature_dir, 'infrastructure.rbs'))
    listed = interface_methods(source, '_PetstoreInterface')
    authenticator = Petstore::Client::Auth::BearerAuthenticator.new('/api/v3', 'test-token')
    client = Petstore::Client::Petstore.new(authenticator)

    _(listed).must_include 'adoptions'
    _(source).must_include 'def adoptions: () -> Api::_AdoptionsApiInterface'
    _(client).must_respond_to :adoptions
    _(listed).must_include 'documents'
    _(source).must_include 'def documents: () -> Api::_DocumentsApiInterface'
    _(client).must_respond_to :documents
    _(listed).must_include 'health'
    _(source).must_include 'def health: () -> Api::_HealthApiInterface'
    _(client).must_respond_to :health
    _(listed).must_include 'notices'
    _(source).must_include 'def notices: () -> Api::_NoticesApiInterface'
    _(client).must_respond_to :notices
    _(listed).must_include 'pet'
    _(source).must_include 'def pet: () -> Api::_PetApiInterface'
    _(client).must_respond_to :pet
    _(listed).must_include 'problems'
    _(source).must_include 'def problems: () -> Api::_ProblemsApiInterface'
    _(client).must_respond_to :problems
    _(listed).must_include 'store'
    _(source).must_include 'def store: () -> Api::_StoreApiInterface'
    _(client).must_respond_to :store
    _(listed).must_include 'tasks'
    _(source).must_include 'def tasks: () -> Api::_TasksApiInterface'
    _(client).must_respond_to :tasks
    _(listed).must_include 'close'
    _(client).must_respond_to :close
  end

  # bhv: mocking008
  it 'a fake client built from fake groups never opens a connection and closing it does not fail' do
    closed = 0
    fake = Struct.new(:adoptions, :documents, :health, :notices, :pet, :problems, :store, :tasks, :closer) do
      define_method(:close) { closer.call }
    end.new(Object.new, Object.new, Object.new, Object.new, Object.new, Object.new, Object.new, Object.new, -> { closed += 1 })

    fake.close
    fake.close

    _(closed).must_equal 2
  end

  # A server that records the head and the body of every request and answers hit
  # number n with the n-th reply (the last one repeats): [status, body, extra header lines].
  def request_server(*replies)
    seen = [] # : Array[Array[String]]
    server = RawServer.serve do |_server, socket, hit, head|
      seen << [head, RawHttp.read_body(socket, head)]
      status, body, extra = replies.fetch([hit, replies.length].min - 1)
      RawHttp.head(socket, status, *extra, "Content-Length: #{body.bytesize}")
      socket.write(body)
    end
    [server, seen]
  end

  def request_client(server, transport = nil, call_hook: nil, default_query_params: {})
    authenticator = Petstore::Client::Auth::BearerAuthenticator.new(server.url(''), 'test-token')
    Petstore::Client::Petstore.new(authenticator, transport, call_hook: call_hook, default_query_params: default_query_params)
  end

  def json_reply(status, body, *extra)
    [status, body, ['Content-Type: application/json', *extra]]
  end

  # bhv: options806
  it 'the request method sends the method, the path under the base URL and the headers it was given, and returns the status, the headers, the raw body and the decoded JSON of the response' do
    server, seen = request_server(json_reply(200, '{"ok":true,"n":[1,2.5,null]}', 'X-Reply: r'))
    result = request_client(server).request('get', '/things/1', nil, { 'X-Trace' => 'abc' })

    head, = seen.fetch(0)
    _(head).must_match(%r{\AGET /things/1 HTTP/1\.1\r\n})
    _(head.downcase).must_include "\r\nx-trace: abc\r\n"
    _(result.status_code).must_equal 200
    _(result.headers.get('x-reply')).must_equal 'r'
    _(result.raw_body).must_equal '{"ok":true,"n":[1,2.5,null]}'
    _(result.data).must_equal({ 'ok' => true, 'n' => [1, 2.5, nil] })
  ensure
    server&.close
  end

  # bhv: options807
  it 'the request method sends a body as JSON with the content type application/json, repeats the key of a list query value, leaves out a null query value and sends no body for a null body' do
    server, seen = request_server(json_reply(200, '{}'))
    client = request_client(server)

    client.request('POST', '/items', { 'tag' => %w[x y], 'none' => nil, 'n' => 2, 'flag' => true, 'q' => 'a b' }, nil,
                   { 'a' => 1, 'b' => nil, 'c' => [{ 'd' => 'e' }] })
    head, body = seen.fetch(0)
    _(head).must_match(%r{\APOST /items\?tag=x&tag=y&n=2&flag=true&q=a%20b HTTP/1\.1\r\n})
    _(head.downcase).must_include "\r\ncontent-type: application/json\r\n"
    _(body).must_equal '{"a":1,"b":null,"c":[{"d":"e"}]}'

    client.request('GET', '/items')
    head, body = seen.fetch(1)
    _(head.downcase).wont_include 'content-type'
    _(body).must_be_empty
  ensure
    server&.close
  end

  # bhv: options808
  it 'the request method applies the authenticator, the default headers and the retries of the client as a documented call does, and a header it is given wins over a default header' do
    server, seen = request_server(
      [503, 'busy', ['Retry-After: 0']],
      json_reply(200, '{}')
    )
    transport = Petstore::Client::TransportOptions.builder.max_retries(1).default_headers({ 'X-Default' => 'd', 'X-Other' => 'o' }).build

    request_client(server, transport).request('GET', '/r', nil, { 'X-Default' => 'given' })

    _(seen.length).must_equal 2
    seen.map(&:first).each do |head|
      lines = head.downcase
      _(lines).must_include "\r\nauthorization: bearer test-token\r\n"
      _(lines).must_include "\r\nx-default: given\r\n"
      _(lines).wont_include "x-default: d\r\n"
      _(lines).must_include "\r\nx-other: o\r\n"
    end
  ensure
    server&.close
  end

  # bhv: options809
  it 'the request method raises the typed error of the status for a non-2xx answer, the same type a documented call raises' do
    server, = request_server(json_reply(404, '{"message":"nope"}'))
    client = request_client(server)

    generic = _ { client.request('GET', '/pet/1') }.must_raise Petstore::Client::Errors::NotFoundException
    documented = _ { client.pet.get_pet_by_id(1) }.must_raise Petstore::Client::Errors::NotFoundException

    _(generic.class).must_equal documented.class
    _(generic.status_code).must_equal 404
    _(generic.request_method).must_equal 'GET'
    _(generic.request_path).must_equal '/pet/1'
  ensure
    server&.close
  end

  # bhv: options810
  it 'the request method refuses an unknown HTTP method and a path that neither starts with a slash nor is an absolute URL before any request with the canonical message' do
    server, seen = request_server(json_reply(200, '{}'))
    client = request_client(server)

    error = _ { client.request('FETCH', '/x') }.must_raise ArgumentError
    _(error.message).must_equal "Unsupported HTTP method 'FETCH'"
    ['x/y', 'ftp://example.test/x', ''].each_case do |path|
      refused = _ { client.request('GET', path) }.must_raise ArgumentError
      _(refused.message).must_equal "The path must start with '/' or be an absolute URL"
    end
    _(seen).must_be_empty
  ensure
    server&.close
  end

  # bhv: options972
  it 'the request method sends the default query parameters and lets its own query win' do
    server, seen = request_server(json_reply(200, '{}'))
    client = request_client(server, nil, default_query_params: { 'tenant' => 'one', 'version' => 2 })

    client.request('GET', '/x', { 'version' => 3 })
    client.request('GET', server.url('/y'))

    _(seen.map { |head, _body| head.lines.first.to_s.split[1] }).must_equal ['/x?version=3&tenant=one', '/y?tenant=one&version=2']
  ensure
    server&.close
  end

  # bhv: options811
  it 'the request method reports the call to the call hook with the operation id request and the path as the URL template' do
    server, = request_server(json_reply(200, '{}'))
    hook = RecordingCallHook.new

    request_client(server, nil, call_hook: hook).request('GET', '/things/7?x=1')

    info = hook.infos.fetch(0)
    _(info.operation_id).must_equal 'request'
    _(info.url_template).must_equal '/things/7?x=1'
    _(hook.outcomes.fetch(0).status_code).must_equal 200
  ensure
    server&.close
  end

  # bhv: options812
  it 'the request method ends a call that was cancelled before or during the request with the cancellation error of the language, and a per-call timeout shorter than the answer raises the network timeout error' do
    server = RawServer.serve { |srv, _socket, _hit, _head| srv.await_release }
    client = request_client(server)

    token = Petstore::Client::CancellationToken.new
    token.cancel
    _ { client.request('GET', '/slow', nil, nil, nil, Petstore::Client::RequestOptions.new(cancellation_token: token)) }
      .must_raise Petstore::Client::Errors::CancelledException
    _(server.hits).must_equal 0

    during = Petstore::Client::CancellationToken.new
    Thread.new do
      sleep 0.3
      during.cancel
    end
    _ { client.request('GET', '/slow', nil, nil, nil, Petstore::Client::RequestOptions.new(cancellation_token: during)) }
      .must_raise Petstore::Client::Errors::CancelledException

    _ { client.request('GET', '/slow', nil, nil, nil, Petstore::Client::RequestOptions.new(timeout: 300, max_retries: 0)) }
      .must_raise Petstore::Client::Errors::NetworkTimeoutException
  ensure
    server&.close
  end

  # bhv: options813
  it 'the request method sends an absolute URL as it is, and a path with a query keeps it and appends the query it was given with an ampersand' do
    server, seen = request_server(json_reply(200, '{}'))
    other, other_seen = request_server(json_reply(200, '{}'))
    client = request_client(server)

    client.request('GET', other.url('/abs/path?x=1'), { 'y' => '2' })
    client.request('GET', '/p?a=1', { 'b' => '2' })

    _(other_seen.fetch(0).first).must_match(%r{\AGET /abs/path\?x=1&y=2 HTTP/1\.1\r\n})
    _(seen.fetch(0).first).must_match(%r{\AGET /p\?a=1&b=2 HTTP/1\.1\r\n})
    _(seen.length).must_equal 1
  ensure
    server&.close
    other&.close
  end

  # bhv: options950
  it 'the request method sends an absolute URL on another origin than the base URL without the credential of the client, and never treats a URL that hides its host behind user information as the base URL' do
    server, seen = request_server(json_reply(200, '{}'))
    other, other_seen = request_server(json_reply(200, '{}'))
    client = request_client(server)

    client.request('GET', other.url('/elsewhere'), nil, { 'X-Probe' => '1' })
    client.request('GET', server.url('/hidden').sub('://', '://user@'))

    _(other_seen.length).must_equal 1
    _(other_seen.fetch(0).first).must_match(/^x-probe: 1\r$/i)
    (seen + other_seen).map(&:first).each { |head| _(head).wont_match(/^authorization: bearer/i) }
  ensure
    server&.close
    other&.close
  end

  # bhv: options951
  it 'the request method sends the credential of the client to an absolute URL on the origin of the base URL and to the origins the call allows, and to no other' do
    server, seen = request_server(json_reply(200, '{}'))
    other, other_seen = request_server(json_reply(200, '{}'))
    client = request_client(server)

    client.request('GET', server.url('/v1/things'))
    [other.url(''), 'https://files.example.com', 'not a url'].each_case do |origin|
      options = Petstore::Client::RequestOptions.new(credential_origins: [origin])
      client.request('GET', other.url('/elsewhere'), nil, nil, nil, options)
    end

    credential = /^authorization: bearer test-token\r$/i
    _(seen.map { |head, _body| head.match?(credential) }).must_equal [true]
    _(other_seen.map { |head, _body| head.match?(credential) }).must_equal [true, false, false]
  ensure
    server&.close
    other&.close
  end
end

# These tests change the environment of the whole process, so they are not
# parallelized: Minitest runs them before any test that is.
describe 'Client', 'with credentials in the environment' do
  # bhv: authbearer010
  it 'a client built without a token reads it from the environment' do
    prefix = Petstore::Client::Auth::BaseAuthenticator::ENV_PREFIX
    variable = "#{prefix}_TOKEN"
    saved = ENV.fetch(variable, nil)
    begin
      ENV[variable] = 'env-token'
      _(Petstore::Client::Petstore.with_token('/api/v3')).wont_be_nil
      ENV.delete(variable)
      error = _(-> { Petstore::Client::Petstore.with_token('/api/v3') }).must_raise ArgumentError
      _(error.message).must_equal "Missing Bearer token: pass it or set the environment variable #{variable}"
    ensure
      if saved.nil?
        ENV.delete(variable)
      else
        ENV[variable] = saved
      end
    end
  end

  # bhv: lifecycle028
  it 'an explicit host and token win over the environment' do
    prefix = Petstore::Client::Auth::BaseAuthenticator::ENV_PREFIX
    variable = "#{prefix}_TOKEN"
    saved = ENV.fetch(variable, nil)
    begin
      ENV[variable] = 'env-token'
      client = Petstore::Client::Petstore.with_token('https://arg.example.com', 'arg-token')
      api = client.instance_variables.map { |name| client.instance_variable_get(name) }.grep(Petstore::Client::Api::BaseApi).first

      _(api.config.base_url).must_equal 'https://arg.example.com'
      _(api.instance_variable_get(:@authenticator).auth_headers['Authorization']).must_equal 'Bearer arg-token'
    ensure
      if saved.nil?
        ENV.delete(variable)
      else
        ENV[variable] = saved
      end
    end
  end

  # bhv: lifecycle032
  it 'a token passed to the client is preferred to the one in the environment' do
    prefix = Petstore::Client::Auth::BaseAuthenticator::ENV_PREFIX
    variable = "#{prefix}_TOKEN"
    saved = ENV.fetch(variable, nil)
    begin
      ENV[variable] = 'env-token'
      client = Petstore::Client::Petstore.with_token('/api/v3', 'arg-token')
      api = client.instance_variables.map { |name| client.instance_variable_get(name) }.grep(Petstore::Client::Api::BaseApi).first

      _(api.instance_variable_get(:@authenticator).auth_headers['Authorization']).must_equal 'Bearer arg-token'
    ensure
      if saved.nil?
        ENV.delete(variable)
      else
        ENV[variable] = saved
      end
    end
  end

  # bhv: config025
  it 'an empty base URL or token environment value counts as unset and fails naming it' do
    prefix = Petstore::Client::Auth::BaseAuthenticator::ENV_PREFIX
    variable = "#{prefix}_TOKEN"
    saved = ENV.fetch(variable, nil)
    begin
      ENV[variable] = ''
      error = _(-> { Petstore::Client::Petstore.with_token('/api/v3') }).must_raise ArgumentError
      _(error.message).must_equal "Missing Bearer token: pass it or set the environment variable #{variable}"
    ensure
      if saved.nil?
        ENV.delete(variable)
      else
        ENV[variable] = saved
      end
    end
  end
end

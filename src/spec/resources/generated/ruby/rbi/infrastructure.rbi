# typed: true

module Petstore
end

module Petstore::Client
  VERSION = T.let(T.unsafe(nil), String)

  module Types
    Builder = T.let(T.unsafe(nil), T.untyped)
    Any = T.let(T.unsafe(nil), T.untyped)
    Required = T.let(T.unsafe(nil), T.untyped)
    String = T.let(T.unsafe(nil), T.untyped)
    Integer = T.let(T.unsafe(nil), T.untyped)
    Float = T.let(T.unsafe(nil), T.untyped)
    Decimal = T.let(T.unsafe(nil), T.untyped)
    Bool = T.let(T.unsafe(nil), T.untyped)
    Date = T.let(T.unsafe(nil), T.untyped)
    DateTime = T.let(T.unsafe(nil), T.untyped)
    Time = T.let(T.unsafe(nil), T.untyped)
    Hash = T.let(T.unsafe(nil), T.untyped)
    Array = T.let(T.unsafe(nil), T.untyped)
    Nil = T.let(T.unsafe(nil), T.untyped)

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.Instance(arg0); end
  end

  class SecretString
    sig { params(arg0: String).void }
    def initialize(arg0); end

    sig { returns(String) }
    def expose; end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def ==(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def eql?(arg0); end

    sig { returns(Integer) }
    def hash; end

    sig { returns(String) }
    def to_s; end

    sig { returns(String) }
    def inspect; end

    sig { params(args: T.untyped).returns(String) }
    def to_json(*args); end

    sig { params(arg0: T.untyped).void }
    def pretty_print(arg0); end

    sig { returns(T.noreturn) }
    def marshal_dump; end
  end

  class CallInfo < Data
    sig { returns(String) }
    attr_reader :operation_id

    sig { returns(String) }
    attr_reader :http_method

    sig { returns(String) }
    attr_reader :url_template

    sig { returns(String) }
    attr_reader :url

    sig { returns(String) }
    attr_reader :server_address

    sig { returns(T.untyped) }
    attr_reader :clock

    sig { returns(T::Array[String]) }
    attr_reader :tags

    sig { returns(String) }
    attr_reader :summary

    sig { returns(T::Boolean) }
    attr_reader :deprecated

    sig { returns(T::Array[T::Array[SecurityRequirement]]) }
    attr_reader :security

    sig { returns(T::Hash[String, String]) }
    attr_reader :extensions

    sig do
      params(
        operation_id: String,
        http_method: String,
        url_template: String,
        url: String,
        server_address: String,
        clock: T.untyped,
        tags: T::Array[String],
        summary: String,
        deprecated: T::Boolean,
        security: T::Array[T::Array[SecurityRequirement]],
        extensions: T::Hash[String, String]
      ).returns(CallInfo)
    end
    def self.new(operation_id:, http_method:, url_template:, url:, server_address:, clock:, tags: T.unsafe(nil), summary: T.unsafe(nil), deprecated: T.unsafe(nil), security: T.unsafe(nil), extensions: T.unsafe(nil)); end

    sig do
      params(
        operation_id: String,
        http_method: String,
        url_template: String,
        url: String,
        server_address: String,
        clock: T.untyped,
        tags: T::Array[String],
        summary: String,
        deprecated: T::Boolean,
        security: T::Array[T::Array[SecurityRequirement]],
        extensions: T::Hash[String, String]
      ).void
    end
    def initialize(operation_id:, http_method:, url_template:, url:, server_address:, clock:, tags: T.unsafe(nil), summary: T.unsafe(nil), deprecated: T.unsafe(nil), security: T.unsafe(nil), extensions: T.unsafe(nil)); end
  end

  class SecurityRequirement < Data
    sig { returns(String) }
    attr_reader :scheme

    sig { returns(T::Array[String]) }
    attr_reader :scopes

    sig { params(scheme: String, scopes: T::Array[String]).returns(SecurityRequirement) }
    def self.new(scheme:, scopes:); end

    sig { params(scheme: String, scopes: T::Array[String]).void }
    def initialize(scheme:, scopes:); end
  end

  class OperationMetadata < Data
    sig { returns(String) }
    attr_reader :operation_id

    sig { returns(String) }
    attr_reader :http_method

    sig { returns(String) }
    attr_reader :url_template

    sig { returns(T::Array[String]) }
    attr_reader :tags

    sig { returns(String) }
    attr_reader :summary

    sig { returns(T::Boolean) }
    attr_reader :deprecated

    sig { returns(T::Array[T::Array[SecurityRequirement]]) }
    attr_reader :security

    sig { returns(T::Hash[String, String]) }
    attr_reader :extensions

    sig do
      params(
        operation_id: String,
        http_method: String,
        url_template: String,
        tags: T::Array[String],
        summary: String,
        deprecated: T::Boolean,
        security: T::Array[T::Array[SecurityRequirement]],
        extensions: T::Hash[String, String]
      ).returns(OperationMetadata)
    end
    def self.new(operation_id:, http_method:, url_template:, tags:, summary:, deprecated:, security:, extensions:); end

    sig do
      params(
        operation_id: String,
        http_method: String,
        url_template: String,
        tags: T::Array[String],
        summary: String,
        deprecated: T::Boolean,
        security: T::Array[T::Array[SecurityRequirement]],
        extensions: T::Hash[String, String]
      ).void
    end
    def initialize(operation_id:, http_method:, url_template:, tags:, summary:, deprecated:, security:, extensions:); end
  end

  class CallOutcome < Data
    sig { returns(Integer) }
    attr_reader :status_code

    sig { returns(T.nilable(ResponseHeaders)) }
    attr_reader :headers

    sig { returns(T.nilable(Exception)) }
    attr_reader :error

    sig { returns(ISO8601::Duration) }
    attr_reader :duration

    sig { returns(T.nilable(Integer)) }
    attr_reader :request_body_size

    sig do
      params(
        status_code: Integer,
        headers: T.nilable(ResponseHeaders),
        error: T.nilable(Exception),
        duration: ISO8601::Duration,
        request_body_size: T.nilable(Integer)
      ).returns(CallOutcome)
    end
    def self.new(status_code:, headers:, error:, duration:, request_body_size: T.unsafe(nil)); end

    sig do
      params(
        status_code: Integer,
        headers: T.nilable(ResponseHeaders),
        error: T.nilable(Exception),
        duration: ISO8601::Duration,
        request_body_size: T.nilable(Integer)
      ).void
    end
    def initialize(status_code:, headers:, error:, duration:, request_body_size: T.unsafe(nil)); end
  end

  class RetryInfo < Data
    sig { returns(Integer) }
    attr_reader :attempt

    sig { returns(ISO8601::Duration) }
    attr_reader :delay

    sig { returns(Integer) }
    attr_reader :status_code

    sig { returns(T.nilable(Exception)) }
    attr_reader :error

    sig do
      params(
        attempt: Integer,
        delay: ISO8601::Duration,
        status_code: Integer,
        error: T.nilable(Exception)
      ).returns(RetryInfo)
    end
    def self.new(attempt:, delay:, status_code:, error:); end
  end

  module CallHook
    class ChainObserver
      sig { params(arg0: T::Array[T.untyped]).void }
      def initialize(arg0); end

      sig { params(arg0: RetryInfo).void }
      def retry(arg0); end

      sig { params(arg0: CallOutcome).void }
      def finish(arg0); end
    end

    class Chain
      sig { params(arg0: T::Array[T.untyped]).void }
      def initialize(arg0); end

      sig { params(arg0: CallInfo, arg1: T::Hash[String, String]).returns(ChainObserver) }
      def start(arg0, arg1); end
    end

    sig { params(args: T.untyped).returns(Chain) }
    def self.chain(*args); end
  end

  class LoggingCallHook
    class Observer
      sig { params(arg0: T.untyped, arg1: CallInfo, arg2: T.nilable(String)).void }
      def initialize(arg0, arg1, arg2); end

      sig { params(arg0: RetryInfo).void }
      def retry(arg0); end

      sig { params(arg0: CallOutcome).void }
      def finish(arg0); end
    end

    sig { params(arg0: T.untyped).void }
    def initialize(arg0); end

    sig { params(arg0: CallInfo, arg1: T::Hash[String, String]).returns(Observer) }
    def start(arg0, arg1); end
  end

  class Configuration
    sig { returns(String) }
    attr_reader :base_url

    sig { returns(T::Hash[String, String]) }
    attr_reader :default_headers

    sig { returns(T.untyped) }
    attr_reader :call_hook

    sig { returns(T::Boolean) }
    attr_reader :validate_constraints

    sig { returns(T::Hash[String, T.untyped]) }
    attr_reader :default_query_params

    sig do
      params(
        base_url: String,
        default_headers: T::Hash[String, String],
        call_hook: T.untyped,
        validate_constraints: T::Boolean,
        default_query_params: T::Hash[String, T.untyped]
      ).void
    end
    def initialize(base_url:, default_headers:, call_hook: T.unsafe(nil), validate_constraints: T.unsafe(nil), default_query_params: T.unsafe(nil)); end

    sig { returns(Configuration::Builder) }
    def self.builder; end

    sig { returns(Configuration) }
    def self.default_configuration; end

    sig { returns(String) }
    def inspect; end

    sig { returns(String) }
    def to_s; end

    class Builder
      sig { params(arg0: String).returns(Builder) }
      def base_url(arg0); end

      sig { params(arg0: String, arg1: String).returns(Builder) }
      def default_header(arg0, arg1); end

      sig { params(arg0: T::Hash[String, String]).returns(Builder) }
      def default_headers(arg0); end

      sig { params(arg0: T::Hash[String, T.untyped]).returns(Builder) }
      def default_query_params(arg0); end

      sig { params(arg0: T.untyped).returns(Builder) }
      def call_hook(arg0); end

      sig { params(arg0: T::Boolean).returns(Builder) }
      def validate_constraints(arg0); end

      sig { params(arg0: ServerConfiguration, arg1: T::Hash[String, String]).returns(Builder) }
      def server(arg0, arg1 = T.unsafe(nil)); end

      sig { returns(Configuration) }
      def build; end
    end
  end

  class TransportOptions
    SENSITIVE_HEADER_NAME = T.let(T.unsafe(nil), Regexp)

    sig { returns(T::Boolean) }
    attr_reader :verify_ssl

    sig { returns(T.nilable(String)) }
    attr_reader :ca_cert_path

    sig { returns(T.nilable(String)) }
    attr_reader :proxy

    sig { returns(T.nilable(Numeric)) }
    attr_reader :timeout

    sig { returns(T::Boolean) }
    attr_reader :follow_redirects

    sig { returns(T.nilable(Integer)) }
    attr_reader :max_redirects

    sig { returns(T.nilable(String)) }
    attr_reader :user_agent

    sig { returns(T::Hash[String, String]) }
    attr_reader :default_headers

    sig { returns(T::Boolean) }
    attr_reader :inject_request_id

    sig { returns(T.nilable(String)) }
    attr_reader :idempotency_header

    sig { returns(T.nilable(String)) }
    attr_reader :attempt_header

    sig { returns(T::Boolean) }
    attr_reader :compress_requests

    sig { returns(Integer) }
    attr_reader :max_retries

    sig { returns(T::Boolean) }
    attr_reader :jitter

    sig { returns(T.untyped) }
    attr_reader :connection

    sig { returns(T.nilable(T.any(Integer, Float))) }
    attr_reader :idle_timeout

    sig { returns(T.nilable(Integer)) }
    attr_reader :max_response_bytes

    sig { returns(T::Hash[String, T.untyped]) }
    attr_reader :content_decoders

    sig { returns(T.nilable(CancellationToken)) }
    attr_reader :cancellation_token

    sig do
      params(
        verify_ssl: T::Boolean,
        ca_cert_path: T.nilable(String),
        proxy: T.nilable(String),
        timeout: T.nilable(Numeric),
        follow_redirects: T::Boolean,
        max_redirects: T.nilable(Integer),
        user_agent: T.nilable(String),
        default_headers: T::Hash[String, String],
        inject_request_id: T::Boolean,
        max_retries: Integer,
        jitter: T::Boolean,
        connection: T.untyped,
        idle_timeout: T.nilable(T.any(Integer, Float)),
        max_response_bytes: T.nilable(Integer),
        content_decoders: T::Hash[String, T.untyped],
        cancellation_token: T.nilable(CancellationToken),
        idempotency_header: T.nilable(String),
        attempt_header: T.nilable(String),
        compress_requests: T::Boolean
      ).void
    end
    def initialize(verify_ssl:, ca_cert_path:, proxy:, timeout:, follow_redirects:, max_redirects:, user_agent:, default_headers:, inject_request_id:, max_retries: T.unsafe(nil), jitter: T.unsafe(nil), connection: T.unsafe(nil), idle_timeout: T.unsafe(nil), max_response_bytes: T.unsafe(nil), content_decoders: T.unsafe(nil), cancellation_token: T.unsafe(nil), idempotency_header: T.unsafe(nil), attempt_header: T.unsafe(nil), compress_requests: T.unsafe(nil)); end

    sig { returns(TransportOptions::Builder) }
    def self.builder; end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.follows_redirects?(arg0); end

    sig { params(arg0: T.nilable(String)).void }
    def self.validate_proxy!(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(Numeric)) }
    def self.validate_timeout!(arg0); end

    sig { params(arg0: T.untyped).returns(Integer) }
    def self.validate_max_retries!(arg0); end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.validate_should_retry!(arg0); end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.validate_max_redirects!(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(T.any(Integer, Float))) }
    def self.validate_idle_timeout!(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(Integer)) }
    def self.validate_max_response_bytes!(arg0); end

    sig { params(arg0: String).returns(String) }
    def self.validate_content_decoder_name!(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(String)) }
    def self.validate_idempotency_header!(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(String)) }
    def self.validate_attempt_header!(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(T::Array[String])) }
    def self.validate_omit_headers!(arg0); end

    sig { params(arg0: T::Hash[String, T.untyped]).returns(T::Hash[String, T.untyped]) }
    def self.validate_content_decoders!(arg0); end

    sig { params(arg0: T.untyped, arg1: T::Boolean, arg2: T.nilable(String), arg3: T.nilable(String)).void }
    def self.validate_connection!(arg0, arg1, arg2, arg3); end

    sig { params(arg0: T::Hash[String, T.untyped]).returns(T::Hash[String, T.untyped]) }
    def self.redact_headers(arg0); end

    sig { params(arg0: T.nilable(String)).returns(T.nilable(String)) }
    def self.redact_url(arg0); end

    sig { params(arg0: String).returns(String) }
    def self.mask_userinfo(arg0); end

    sig { params(arg0: String).returns(T::Boolean) }
    def self.sensitive_header?(arg0); end

    sig { returns(String) }
    def inspect; end

    sig { returns(String) }
    def to_s; end

    class Builder
      sig { params(arg0: T::Boolean).returns(Builder) }
      def verify_ssl(arg0); end

      sig { params(arg0: T.nilable(String)).returns(Builder) }
      def ca_cert_path(arg0); end

      sig { params(arg0: T.nilable(String)).returns(Builder) }
      def proxy(arg0); end

      sig { params(arg0: T.nilable(Numeric)).returns(Builder) }
      def timeout(arg0); end

      sig { params(arg0: T::Boolean).returns(Builder) }
      def follow_redirects(arg0); end

      sig { params(arg0: T.nilable(Integer)).returns(Builder) }
      def max_redirects(arg0); end

      sig { params(arg0: T.nilable(String)).returns(Builder) }
      def user_agent(arg0); end

      sig { params(arg0: String, arg1: String).returns(Builder) }
      def default_header(arg0, arg1); end

      sig { params(arg0: T::Hash[String, String]).returns(Builder) }
      def default_headers(arg0); end

      sig { params(arg0: T::Boolean).returns(Builder) }
      def inject_request_id(arg0); end

      sig { params(arg0: T.nilable(String)).returns(Builder) }
      def idempotency_header(arg0); end

      sig { params(arg0: T.nilable(String)).returns(Builder) }
      def attempt_header(arg0); end

      sig { params(arg0: T::Boolean).returns(Builder) }
      def compress_requests(arg0); end

      sig { params(arg0: Integer).returns(Builder) }
      def max_retries(arg0); end

      sig { params(arg0: T::Boolean).returns(Builder) }
      def jitter(arg0); end

      sig { params(arg0: T.untyped).returns(Builder) }
      def connection(arg0); end

      sig { params(arg0: T.nilable(T.any(Integer, Float))).returns(Builder) }
      def idle_timeout(arg0); end

      sig { params(arg0: T.nilable(Integer)).returns(Builder) }
      def max_response_bytes(arg0); end

      sig { params(arg0: String, arg1: T.untyped).returns(Builder) }
      def content_decoder(arg0, arg1); end

      sig { params(arg0: T.nilable(CancellationToken)).returns(Builder) }
      def cancellation_token(arg0); end

      sig { returns(TransportOptions) }
      def build; end
    end
  end

  class ServerVariable
    sig { returns(String) }
    attr_reader :default_value

    sig { returns(T.nilable(String)) }
    attr_reader :description

    sig { returns(T::Array[String]) }
    attr_reader :enum_values

    sig { params(default_value: String, description: T.nilable(String), enum_values: T::Array[String]).void }
    def initialize(default_value:, description: T.unsafe(nil), enum_values: T.unsafe(nil)); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def ==(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def eql?(arg0); end

    sig { returns(Integer) }
    def hash; end
  end

  class ServerConfiguration
    sig { returns(String) }
    attr_reader :url_template

    sig { returns(T.nilable(String)) }
    attr_reader :description

    sig { returns(T::Hash[String, ServerVariable]) }
    attr_reader :variables

    sig { returns(T.nilable(String)) }
    attr_reader :name

    sig do
      params(
        url_template: String,
        description: T.nilable(String),
        variables: T::Hash[String, ServerVariable],
        name: T.nilable(String)
      ).void
    end
    def initialize(url_template:, description: T.unsafe(nil), variables: T.unsafe(nil), name: T.unsafe(nil)); end

    sig { params(arg0: T::Hash[String, String]).returns(String) }
    def url(arg0 = T.unsafe(nil)); end
  end

  module Servers
    SERVER_0 = T.let(T.unsafe(nil), ServerConfiguration)
    SERVER_1 = T.let(T.unsafe(nil), ServerConfiguration)
    SERVER_2 = T.let(T.unsafe(nil), ServerConfiguration)
    ALL = T.let(T.unsafe(nil), T::Array[ServerConfiguration])

    sig { params(arg0: String).returns(ServerConfiguration) }
    def self.by_name(arg0); end
  end

  # The headers of a response, every value of each header kept in order and
  # never joined. get returns the first value; get_fields returns every value.
  # Frozen after construction.
  class ResponseHeaders
    sig { params(arg0: T.nilable(T::Hash[T.untyped, T.untyped])).void }
    def initialize(arg0 = T.unsafe(nil)); end

    sig do
      params(
        arg0: T.nilable(T.any(ResponseHeaders, T::Hash[T.untyped, T.untyped]))
      ).returns(T.nilable(ResponseHeaders))
    end
    def self.wrap(arg0); end

    sig { params(arg0: String).returns(T.nilable(String)) }
    def get(arg0); end

    sig { params(arg0: String).returns(T::Array[String]) }
    def get_fields(arg0); end

    sig { returns(T::Hash[String, T::Array[String]]) }
    def to_h; end

    sig { returns(T::Array[String]) }
    def names; end

    sig { returns(T::Boolean) }
    def empty?; end

    sig { params(args: String).returns(ResponseHeaders) }
    def without(*args); end
  end

  class ApiHttpResponse
    sig { returns(Integer) }
    attr_reader :status_code

    sig { returns(String) }
    attr_reader :body

    sig { returns(ResponseHeaders) }
    attr_reader :headers

    sig { params(status_code: Integer, body: String, headers: T.any(ResponseHeaders, T::Hash[String, String])).void }
    def initialize(status_code:, body:, headers:); end
  end

  class ApiResult
    extend T::Generic
    Elem = type_member

    sig { returns(Integer) }
    attr_reader :status_code

    sig { returns(Elem) }
    attr_reader :data

    sig { returns(String) }
    attr_reader :raw_body

    sig { returns(ResponseHeaders) }
    attr_reader :headers

    sig do
      params(
        status_code: Integer,
        data: Elem,
        raw_body: String,
        headers: T.any(ResponseHeaders, T::Hash[String, String])
      ).void
    end
    def initialize(status_code:, data:, raw_body:, headers:); end
  end

  class BuiltRequest
    sig { returns(String) }
    attr_reader :method

    sig { returns(String) }
    attr_reader :url

    sig { returns(T::Hash[String, String]) }
    attr_reader :headers

    sig { returns(T.nilable(T.any(String, BodySource))) }
    attr_reader :body

    sig do
      params(
        method: String,
        url: String,
        headers: T::Hash[String, String],
        body: T.nilable(T.any(String, BodySource))
      ).void
    end
    def initialize(method:, url:, headers:, body:); end

    sig { returns(String) }
    def inspect; end

    sig { returns(String) }
    def to_s; end
  end

  class ApiStreamResponse
    sig { returns(Integer) }
    attr_reader :status_code

    sig { returns(ResponseHeaders) }
    attr_reader :headers

    sig { returns(T.untyped) }
    attr_reader :body

    sig { params(status_code: Integer, headers: T.any(ResponseHeaders, T::Hash[String, String]), body: T.untyped).void }
    def initialize(status_code:, headers:, body:); end

    sig { params(arg0: Integer).returns(ApiHttpResponse) }
    def read_bounded(arg0); end

    sig { void }
    def close; end

    sig { returns(String) }
    def inspect; end

    sig { returns(String) }
    def to_s; end
  end

  class CancellationToken
    sig { void }
    def initialize; end

    sig { void }
    def cancel; end

    sig { returns(T::Boolean) }
    def cancelled?; end

    sig { params(blk: T.proc.void).returns(T.proc.void) }
    def on_cancel(&blk); end

    sig do
      type_parameters(:T).params(
        arg0: T.nilable(CancellationToken),
        blk: T.proc.returns(T.type_parameter(:T))
      ).returns(T.type_parameter(:T))
    end
    def self.guard(arg0, &blk); end
  end

  class BodySource
    LABELS = T.let(T.unsafe(nil), T::Hash[Symbol, String])

    class Parts
      CHUNK = T.let(T.unsafe(nil), Integer)

      sig { params(arg0: T::Array[T.any(String, BodySource)]).void }
      def initialize(arg0); end

      sig { params(length: T.nilable(Integer), outbuf: T.nilable(String)).returns(T.nilable(String)) }
      def read(length = T.unsafe(nil), outbuf = T.unsafe(nil)); end

      sig { params(length: Integer, outbuf: T.nilable(String)).returns(String) }
      def readpartial(length, outbuf = T.unsafe(nil)); end

      sig { void }
      def close; end
    end

    sig { params(arg0: T::Array[T.any(String, BodySource)]).returns(BodySource) }
    def self.composed(arg0); end

    sig { params(arg0: String).returns(BodySource) }
    def self.of(arg0); end

    sig { params(arg0: T.any(String, Pathname)).returns(BodySource) }
    def self.of_file(arg0); end

    sig do
      params(
        arg0: T.untyped,
        length: T.nilable(Integer),
        blk: T.nilable(T.proc.returns(T.untyped))
      ).returns(BodySource)
    end
    def self.from_factory(arg0 = T.unsafe(nil), length: T.unsafe(nil), &blk); end

    sig { params(arg0: T.untyped, length: T.nilable(Integer)).returns(BodySource) }
    def self.once(arg0, length: T.unsafe(nil)); end

    sig { returns(T.nilable(String)) }
    attr_reader :bytes

    sig { returns(T::Boolean) }
    def replayable?; end

    sig { returns(T.nilable(Integer)) }
    def length; end

    sig { returns(T.untyped) }
    def open; end

    sig { params(arg0: T.untyped).void }
    def release(arg0); end

    sig { returns(T.nilable(String)) }
    attr_reader :filename

    sig { returns(T.nilable(String)) }
    attr_reader :content_type

    sig { params(arg0: T.nilable(String)).returns(BodySource) }
    def with_filename(arg0); end

    sig { params(arg0: T.nilable(String)).returns(BodySource) }
    def with_content_type(arg0); end

    sig { returns(String) }
    def to_s; end

    sig { returns(String) }
    def inspect; end
  end

  class ByteStream
    CHUNK_SIZE = T.let(T.unsafe(nil), Integer)

    sig { returns(Integer) }
    attr_reader :status_code

    sig { returns(ResponseHeaders) }
    attr_reader :headers

    sig do
      params(
        status_code: Integer,
        headers: T.any(ResponseHeaders, T::Hash[String, String]),
        source: T.untyped
      ).void
    end
    def initialize(status_code:, headers:, source:); end

    sig { params(length: T.nilable(Integer), outbuf: T.nilable(String)).returns(T.nilable(String)) }
    def read(length = T.unsafe(nil), outbuf = T.unsafe(nil)); end

    sig { params(arg0: Integer).returns(T.nilable(String)) }
    def read_partial(arg0 = T.unsafe(nil)); end

    sig do
      params(
        arg0: Integer,
        blk: T.nilable(T.proc.params(arg0: String).void)
      ).returns(T.any(T::Enumerator[String], ByteStream))
    end
    def each(arg0 = T.unsafe(nil), &blk); end

    sig { returns(String) }
    def read_all; end

    sig { void }
    def close; end

    sig { returns(String) }
    def inspect; end

    sig { returns(String) }
    def to_s; end
  end

  class ServerSentEvent < Data
    sig { returns(T.nilable(String)) }
    attr_reader :id

    sig { returns(String) }
    attr_reader :event

    sig { returns(T.untyped) }
    attr_reader :data

    sig { returns(T.nilable(Integer)) }
    attr_reader :retry

    sig { returns(String) }
    attr_reader :raw

    sig do
      params(
        id: T.nilable(String),
        event: String,
        data: T.untyped,
        retry: T.nilable(Integer),
        raw: String
      ).returns(ServerSentEvent)
    end
    def self.new(id:, event:, data:, retry:, raw:); end

    sig { returns(String) }
    def inspect; end

    sig { returns(String) }
    def to_s; end
  end

  class StreamOptions
    sig { returns(T.nilable(T.any(Integer, Float))) }
    attr_reader :idle_timeout

    sig { returns(T.nilable(Integer)) }
    attr_reader :max_reconnects

    sig { returns(T.nilable(Integer)) }
    attr_reader :reconnect_delay

    sig { returns(T.nilable(String)) }
    attr_reader :last_event_id

    sig { returns(T.nilable(Integer)) }
    attr_reader :max_event_bytes

    sig do
      params(
        idle_timeout: T.nilable(T.any(Integer, Float)),
        max_reconnects: T.nilable(Integer),
        reconnect_delay: T.nilable(Integer),
        last_event_id: T.nilable(String),
        max_event_bytes: T.nilable(Integer)
      ).void
    end
    def initialize(idle_timeout: T.unsafe(nil), max_reconnects: T.unsafe(nil), reconnect_delay: T.unsafe(nil), last_event_id: T.unsafe(nil), max_event_bytes: T.unsafe(nil)); end

    sig { returns(String) }
    def inspect; end

    sig { returns(String) }
    def to_s; end
  end

  class RequestOptions
    sig { returns(T.nilable(Numeric)) }
    attr_reader :timeout

    sig { returns(T.nilable(Integer)) }
    attr_reader :max_retries

    sig { returns(T.nilable(CancellationToken)) }
    attr_reader :cancellation_token

    sig { returns(T.nilable(T::Array[String])) }
    attr_reader :credential_origins

    sig { returns(T.nilable(T::Array[String])) }
    attr_reader :omit_headers

    sig { returns(T.nilable(T.proc.params(arg0: RetryInfo, arg1: T::Boolean).returns(T::Boolean))) }
    attr_reader :should_retry

    sig do
      params(
        timeout: T.nilable(Numeric),
        max_retries: T.nilable(Integer),
        cancellation_token: T.nilable(CancellationToken),
        credential_origins: T.nilable(T::Array[String]),
        omit_headers: T.nilable(T::Array[String]),
        should_retry: T.nilable(T.proc.params(arg0: RetryInfo, arg1: T::Boolean).returns(T::Boolean))
      ).void
    end
    def initialize(timeout: T.unsafe(nil), max_retries: T.unsafe(nil), cancellation_token: T.unsafe(nil), credential_origins: T.unsafe(nil), omit_headers: T.unsafe(nil), should_retry: T.unsafe(nil)); end
  end

  module EventStream
    class TooLongError < StandardError
    end

    class RawEvent < Data
      sig { returns(T.nilable(String)) }
      attr_reader :id

      sig { returns(String) }
      attr_reader :event

      sig { returns(String) }
      attr_reader :data

      sig { returns(T.nilable(Integer)) }
      attr_reader :retry

      sig { params(id: T.nilable(String), event: String, data: String, retry: T.nilable(Integer)).returns(RawEvent) }
      def self.new(id:, event:, data:, retry:); end
    end

    class LineReader
      CHUNK_SIZE = T.let(T.unsafe(nil), Integer)

      sig { params(arg0: T.untyped, arg1: Integer).void }
      def initialize(arg0, arg1); end

      sig { returns(T::Boolean) }
      def terminated?; end

      sig { returns(T.nilable(String)) }
      def read_line; end
    end

    class SseParser
      sig { returns(String) }
      attr_reader :last_event_id

      sig { returns(T.nilable(Integer)) }
      attr_reader :server_retry

      sig { params(arg0: T.untyped, arg1: Integer, arg2: T.nilable(String)).void }
      def initialize(arg0, arg1, arg2); end

      sig { returns(T.nilable(RawEvent)) }
      def next_event; end
    end
  end

  class JsonLinesStream
    include Enumerable
    extend T::Generic
    Elem = type_member { { fixed: T.untyped } }
    RECORD_SEPARATOR = T.let(T.unsafe(nil), String)
    MULTIPART_MIXED = T.let(T.unsafe(nil), Regexp)
    RECORD_MEDIA_TYPE = T.let(T.unsafe(nil), Regexp)
    LINE_MEDIA_TYPE = T.let(T.unsafe(nil), Regexp)
    BOUNDARY_PARAMETER = T.let(T.unsafe(nil), Regexp)

    sig do
      params(
        source: ByteStream,
        decoder: T.nilable(T.proc.params(arg0: String).returns(T.untyped)),
        max_line_bytes: Integer,
        method: String,
        path: String,
        record_separated: T::Boolean
      ).void
    end
    def initialize(source:, decoder:, max_line_bytes:, method:, path:, record_separated: T.unsafe(nil)); end

    sig { returns(Integer) }
    def status_code; end

    sig { returns(ResponseHeaders) }
    def headers; end

    sig { params(blk: T.proc.params(arg0: T.untyped).void).returns(T.self_type) }
    sig { returns(T::Enumerator[T.untyped]) }
    def each(&blk); end

    sig { void }
    def close; end

    sig { returns(String) }
    def inspect; end

    sig { returns(String) }
    def to_s; end
  end

  class SseStream
    include Enumerable
    extend T::Generic
    Elem = type_member { { fixed: ServerSentEvent } }
    MAX_RECONNECT_DELAY_MS = T.let(T.unsafe(nil), Integer)
    RETRY_AFTER_CAP_MS = T.let(T.unsafe(nil), Integer)
    RECONNECTABLE_STATUSES = T.let(T.unsafe(nil), T::Array[Integer])

    sig do
      params(
        opener: T.untyped,
        decoder: T.nilable(T.proc.params(arg0: String).returns(T.untyped)),
        terminator: T.nilable(String),
        options: T.nilable(StreamOptions),
        has_body: T::Boolean,
        method: String,
        path: String,
        single_use_body: T::Boolean,
        clock: T.untyped,
        jitter: T::Boolean
      ).returns(SseStream)
    end
    def self.open(opener:, decoder:, terminator:, options:, has_body:, method:, path:, single_use_body: T.unsafe(nil), clock: T.unsafe(nil), jitter: T.unsafe(nil)); end

    sig { params(arg0: T.untyped, arg1: String, arg2: String, arg3: String).returns(ByteStream) }
    def self.connect_to(arg0, arg1, arg2, arg3); end

    sig do
      params(
        arg0: Integer,
        arg1: Integer,
        arg2: T.nilable(Integer),
        arg3: T.nilable(Integer),
        arg4: Float
      ).returns(Integer)
    end
    def self.reconnect_wait_ms(arg0, arg1, arg2, arg3, arg4); end

    sig { returns(String) }
    attr_reader :last_event_id

    sig { returns(Integer) }
    def status_code; end

    sig { returns(ResponseHeaders) }
    def headers; end

    sig { params(blk: T.proc.params(arg0: ServerSentEvent).void).returns(T.self_type) }
    sig { returns(T::Enumerator[ServerSentEvent]) }
    def each(&blk); end

    sig { void }
    def close; end

    sig { returns(String) }
    def inspect; end

    sig { returns(String) }
    def to_s; end
  end

  class Page
    extend T::Generic
    Elem = type_member
    C = type_member

    sig { returns(T::Array[Elem]) }
    attr_reader :items

    sig { returns(T.nilable(C)) }
    attr_reader :next_cursor

    sig { returns(ApiResult[T.untyped]) }
    attr_reader :result

    sig { params(items: T::Array[Elem], next_cursor: T.nilable(C), result: ApiResult[T.untyped]).void }
    def initialize(items:, next_cursor:, result:); end

    sig { returns(String) }
    def inspect; end

    sig { returns(String) }
    def to_s; end
  end

  module LinkHeader
    class Link < Struct
      extend T::Generic
      Elem = type_member { { fixed: T.untyped } }

      sig { returns(String) }
      attr_accessor :target

      sig { returns(T::Array[String]) }
      attr_accessor :relations

      sig { params(arg0: String, arg1: T::Array[String]).returns(Link) }
      def self.new(arg0, arg1); end
    end

    sig { params(arg0: T.nilable(String)).returns(T.nilable(String)) }
    def self.next_target(arg0); end

    sig { params(arg0: String).returns(T::Array[Link]) }
    def self.parse(arg0); end
  end

  class Paginator
    extend T::Generic
    Elem = type_member
    C = type_member
    include Enumerable

    class CursorPages
      extend T::Generic
      Elem = type_member
      C = type_member

      sig do
        params(
          arg0: T.nilable(C),
          arg1: T.proc.params(arg0: T.nilable(C)).returns(ApiResult[T.untyped]),
          arg2: T.proc.params(arg0: T.untyped).returns(T.nilable(T::Array[Elem])),
          arg3: T.proc.params(arg0: T.nilable(C), arg1: T.untyped, arg2: T::Array[Elem]).returns(T.nilable(C)),
          arg4: String
        ).void
      end
      def initialize(arg0, arg1, arg2, arg3, arg4); end

      sig { returns(T.nilable(Page[Elem, C])) }
      def next_page; end
    end

    class LinkPages
      extend T::Generic
      Elem = type_member

      sig do
        params(
          arg0: String,
          arg1: T.proc.params(arg0: T.nilable(String)).returns(ApiResult[T.untyped]),
          arg2: T.proc.params(arg0: T.untyped).returns(T.nilable(T::Array[Elem])),
          arg3: T.proc.params(arg0: ApiResult[T.untyped]).returns(T.nilable(String)),
          arg4: String
        ).void
      end
      def initialize(arg0, arg1, arg2, arg3, arg4); end

      sig { returns(T.nilable(Page[Elem, NilClass])) }
      def next_page; end

      sig { params(arg0: ResponseHeaders).returns(T.nilable(String)) }
      def self.link_header_of(arg0); end
    end

    sig do
      type_parameters(:T, :C).params(
        start: T.nilable(T.type_parameter(:C)),
        fetch: T.proc.params(arg0: T.nilable(T.type_parameter(:C))).returns(ApiResult[T.untyped]),
        items: T.untyped,
        next_cursor: T.untyped,
        request_path: String,
        has_more: T.untyped
      ).returns(Paginator[T.type_parameter(:T), T.type_parameter(:C)])
    end
    def self.of_cursor(start:, fetch:, items:, next_cursor:, request_path:, has_more: T.unsafe(nil)); end

    sig do
      type_parameters(:T).params(
        start: T.nilable(Integer),
        fetch: T.proc.params(arg0: T.nilable(Integer)).returns(ApiResult[T.untyped]),
        items: T.untyped,
        request_path: String,
        has_more: T.untyped
      ).returns(Paginator[T.type_parameter(:T), Integer])
    end
    def self.of_offset(start:, fetch:, items:, request_path:, has_more: T.unsafe(nil)); end

    sig do
      type_parameters(:T).params(
        start: T.nilable(Integer),
        fetch: T.proc.params(arg0: T.nilable(Integer)).returns(ApiResult[T.untyped]),
        items: T.untyped,
        request_path: String,
        has_more: T.untyped
      ).returns(Paginator[T.type_parameter(:T), Integer])
    end
    def self.of_page(start:, fetch:, items:, request_path:, has_more: T.unsafe(nil)); end

    sig do
      type_parameters(:T).params(
        base_url: String,
        fetch: T.proc.params(arg0: T.nilable(String)).returns(ApiResult[T.untyped]),
        items: T.untyped,
        request_path: String
      ).returns(Paginator[T.type_parameter(:T), NilClass])
    end
    def self.of_link(base_url:, fetch:, items:, request_path:); end

    sig do
      type_parameters(:T).params(
        base_url: String,
        fetch: T.proc.params(arg0: T.nilable(String)).returns(ApiResult[T.untyped]),
        items: T.untyped,
        next_url: T.untyped,
        request_path: String
      ).returns(Paginator[T.type_parameter(:T), NilClass])
    end
    def self.of_next_url(base_url:, fetch:, items:, next_url:, request_path:); end

    sig { params(arg0: T.proc.returns(T.untyped)).void }
    def initialize(arg0); end

    sig { params(blk: T.proc.params(arg0: Elem).void).returns(T.self_type) }
    sig { returns(T::Enumerator[Elem]) }
    def each(&blk); end

    sig { returns(T::Enumerator[Elem]) }
    def items; end

    sig { returns(T::Enumerator[Page[Elem, C]]) }
    def pages; end
  end

  class StreamBody
    CLOSED_MESSAGE = T.let(T.unsafe(nil), String)
    QUEUE_CAPACITY = T.let(T.unsafe(nil), Integer)
    ABORT_WAIT_S = T.let(T.unsafe(nil), Integer)
    WAIT_SLICE_S = T.let(T.unsafe(nil), Float)
    SINK_KEY = T.let(T.unsafe(nil), Symbol)

    sig { returns(T.nilable(Integer)) }
    attr_reader :status

    sig { returns(T.nilable(ResponseHeaders)) }
    attr_reader :headers

    sig { params(method: String, url: String, idle_ms: T.nilable(T.any(Integer, Float)), clock: T.untyped).void }
    def initialize(method:, url:, idle_ms:, clock: T.unsafe(nil)); end

    sig { params(blk: T.proc.params(arg0: StreamBody).void).returns(StreamBody) }
    def start(&blk); end

    sig { params(arg0: Integer, arg1: T.untyped).void }
    def push_head(arg0, arg1); end

    sig { params(arg0: String).void }
    def push_data(arg0); end

    sig { params(arg0: T.nilable(Float)).returns(T.nilable(StreamBody)) }
    def await_head(arg0); end

    sig { params(arg0: T.nilable(String)).void }
    def decode_with(arg0); end

    sig { params(blk: T.proc.params(arg0: StreamBody).void).void }
    def on_release(&blk); end

    sig { params(arg0: Integer).returns(T.nilable(String)) }
    def read(arg0); end

    sig { void }
    def close; end

    sig { void }
    def cancel; end

    sig { params(arg0: CancellationToken).void }
    def bind_cancellation(arg0); end
  end

  module Errors
    class OpenAPIException < StandardError
    end

    class ApiException < ::Petstore::Client::Errors::OpenAPIException
      sig { returns(Integer) }
      attr_reader :status_code

      sig { returns(T.nilable(ResponseHeaders)) }
      attr_reader :response_headers

      sig { returns(T.nilable(String)) }
      attr_reader :response_body

      sig { returns(T.untyped) }
      attr_reader :error_body

      sig { returns(T.nilable(String)) }
      attr_reader :request_method

      sig { returns(T.nilable(String)) }
      attr_reader :request_path

      sig do
        params(
          arg0: Integer,
          arg1: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          arg2: T.nilable(String),
          request_method: T.nilable(String),
          request_path: T.nilable(String),
          error_schemas: T.nilable(T::Hash[String, T.untyped])
        ).returns(ApiException)
      end
      def self.from_response(arg0, arg1, arg2, request_method: T.unsafe(nil), request_path: T.unsafe(nil), error_schemas: T.unsafe(nil)); end

      sig do
        params(
          arg0: Integer,
          arg1: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          arg2: T.nilable(String),
          request_method: T.nilable(String),
          request_path: T.nilable(String),
          description: T.nilable(String)
        ).returns(ApiException)
      end
      def self.from_error_response(arg0, arg1, arg2, request_method: T.unsafe(nil), request_path: T.unsafe(nil), description: T.unsafe(nil)); end

      sig do
        params(
          arg0: Integer,
          arg1: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          arg2: T.nilable(String),
          request_method: T.nilable(String),
          request_path: T.nilable(String),
          marked_field: T.nilable(String),
          description: T.nilable(String)
        ).returns(ApiException)
      end
      def self.status_error(arg0, arg1, arg2, request_method: T.unsafe(nil), request_path: T.unsafe(nil), marked_field: T.unsafe(nil), description: T.unsafe(nil)); end

      sig do
        params(
          arg0: Integer,
          arg1: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          arg2: T.nilable(String),
          arg3: Exception,
          request_method: T.nilable(String),
          request_path: T.nilable(String),
          marked_field: T.nilable(String),
          description: T.nilable(String)
        ).returns(ApiException)
      end
      def self.status_fallback(arg0, arg1, arg2, arg3, request_method: T.unsafe(nil), request_path: T.unsafe(nil), marked_field: T.unsafe(nil), description: T.unsafe(nil)); end

      sig do
        params(
          arg0: Integer,
          arg1: T.nilable(String),
          marked_field: T.nilable(String),
          description: T.nilable(String)
        ).returns(String)
      end
      def self.message_of(arg0, arg1, marked_field: T.unsafe(nil), description: T.unsafe(nil)); end

      MESSAGE_FIELDS = T.let(T.unsafe(nil), T::Array[String])
      MAX_MESSAGE_BYTES = T.let(T.unsafe(nil), Integer)
      PLAIN_LINE = T.let(T.unsafe(nil), Regexp)

      sig { params(arg0: T.untyped).void }
      def initialize(arg0 = T.unsafe(nil)); end

      sig { returns(String) }
      def detail_message; end

      sig { returns(String) }
      def message; end

      sig { params(arg0: T.untyped).returns(T.untyped) }
      def typed_error_body(arg0); end

      sig { returns(T::Boolean) }
      def retryable?; end

      sig { returns(T.nilable(String)) }
      def request_id; end

      MAX_RENDERED_BODY_BYTES = T.let(T.unsafe(nil), Integer)
      CREDENTIAL_RESPONSE_HEADERS = T.let(T.unsafe(nil), T::Array[String])
    end

    class ClientException < ApiException
    end

    class BadRequestException < ClientException
      sig do
        params(
          message: T.nilable(String),
          response_body: T.nilable(String),
          response_headers: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          error_body: T.untyped,
          request_method: T.nilable(String),
          request_path: T.nilable(String)
        ).void
      end
      def initialize(message: T.unsafe(nil), response_body: T.unsafe(nil), response_headers: T.unsafe(nil), error_body: T.unsafe(nil), request_method: T.unsafe(nil), request_path: T.unsafe(nil)); end
    end

    class UnauthorizedException < ClientException
      sig do
        params(
          message: T.nilable(String),
          response_body: T.nilable(String),
          response_headers: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          error_body: T.untyped,
          request_method: T.nilable(String),
          request_path: T.nilable(String)
        ).void
      end
      def initialize(message: T.unsafe(nil), response_body: T.unsafe(nil), response_headers: T.unsafe(nil), error_body: T.unsafe(nil), request_method: T.unsafe(nil), request_path: T.unsafe(nil)); end
    end

    class ForbiddenException < ClientException
      sig do
        params(
          message: T.nilable(String),
          response_body: T.nilable(String),
          response_headers: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          error_body: T.untyped,
          request_method: T.nilable(String),
          request_path: T.nilable(String)
        ).void
      end
      def initialize(message: T.unsafe(nil), response_body: T.unsafe(nil), response_headers: T.unsafe(nil), error_body: T.unsafe(nil), request_method: T.unsafe(nil), request_path: T.unsafe(nil)); end
    end

    class NotFoundException < ClientException
      sig do
        params(
          message: T.nilable(String),
          response_body: T.nilable(String),
          response_headers: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          error_body: T.untyped,
          request_method: T.nilable(String),
          request_path: T.nilable(String)
        ).void
      end
      def initialize(message: T.unsafe(nil), response_body: T.unsafe(nil), response_headers: T.unsafe(nil), error_body: T.unsafe(nil), request_method: T.unsafe(nil), request_path: T.unsafe(nil)); end
    end

    class ConflictException < ClientException
      sig do
        params(
          message: T.nilable(String),
          response_body: T.nilable(String),
          response_headers: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          error_body: T.untyped,
          request_method: T.nilable(String),
          request_path: T.nilable(String)
        ).void
      end
      def initialize(message: T.unsafe(nil), response_body: T.unsafe(nil), response_headers: T.unsafe(nil), error_body: T.unsafe(nil), request_method: T.unsafe(nil), request_path: T.unsafe(nil)); end
    end

    class PaymentRequiredException < ClientException
      sig do
        params(
          message: T.nilable(String),
          response_body: T.nilable(String),
          response_headers: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          error_body: T.untyped,
          request_method: T.nilable(String),
          request_path: T.nilable(String)
        ).void
      end
      def initialize(message: T.unsafe(nil), response_body: T.unsafe(nil), response_headers: T.unsafe(nil), error_body: T.unsafe(nil), request_method: T.unsafe(nil), request_path: T.unsafe(nil)); end
    end

    class MethodNotAllowedException < ClientException
      sig do
        params(
          message: T.nilable(String),
          response_body: T.nilable(String),
          response_headers: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          error_body: T.untyped,
          request_method: T.nilable(String),
          request_path: T.nilable(String)
        ).void
      end
      def initialize(message: T.unsafe(nil), response_body: T.unsafe(nil), response_headers: T.unsafe(nil), error_body: T.unsafe(nil), request_method: T.unsafe(nil), request_path: T.unsafe(nil)); end
    end

    class RequestTimeoutException < ClientException
      sig do
        params(
          message: T.nilable(String),
          response_body: T.nilable(String),
          response_headers: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          error_body: T.untyped,
          request_method: T.nilable(String),
          request_path: T.nilable(String)
        ).void
      end
      def initialize(message: T.unsafe(nil), response_body: T.unsafe(nil), response_headers: T.unsafe(nil), error_body: T.unsafe(nil), request_method: T.unsafe(nil), request_path: T.unsafe(nil)); end
    end

    class GoneException < ClientException
      sig do
        params(
          message: T.nilable(String),
          response_body: T.nilable(String),
          response_headers: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          error_body: T.untyped,
          request_method: T.nilable(String),
          request_path: T.nilable(String)
        ).void
      end
      def initialize(message: T.unsafe(nil), response_body: T.unsafe(nil), response_headers: T.unsafe(nil), error_body: T.unsafe(nil), request_method: T.unsafe(nil), request_path: T.unsafe(nil)); end
    end

    class PayloadTooLargeException < ClientException
      sig do
        params(
          message: T.nilable(String),
          response_body: T.nilable(String),
          response_headers: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          error_body: T.untyped,
          request_method: T.nilable(String),
          request_path: T.nilable(String)
        ).void
      end
      def initialize(message: T.unsafe(nil), response_body: T.unsafe(nil), response_headers: T.unsafe(nil), error_body: T.unsafe(nil), request_method: T.unsafe(nil), request_path: T.unsafe(nil)); end
    end

    class UnsupportedMediaTypeException < ClientException
      sig do
        params(
          message: T.nilable(String),
          response_body: T.nilable(String),
          response_headers: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          error_body: T.untyped,
          request_method: T.nilable(String),
          request_path: T.nilable(String)
        ).void
      end
      def initialize(message: T.unsafe(nil), response_body: T.unsafe(nil), response_headers: T.unsafe(nil), error_body: T.unsafe(nil), request_method: T.unsafe(nil), request_path: T.unsafe(nil)); end
    end

    class LockedException < ClientException
      sig do
        params(
          message: T.nilable(String),
          response_body: T.nilable(String),
          response_headers: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          error_body: T.untyped,
          request_method: T.nilable(String),
          request_path: T.nilable(String)
        ).void
      end
      def initialize(message: T.unsafe(nil), response_body: T.unsafe(nil), response_headers: T.unsafe(nil), error_body: T.unsafe(nil), request_method: T.unsafe(nil), request_path: T.unsafe(nil)); end
    end

    class NotImplementedException < ServerException
      sig do
        params(
          message: T.nilable(String),
          response_body: T.nilable(String),
          response_headers: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          error_body: T.untyped,
          request_method: T.nilable(String),
          request_path: T.nilable(String)
        ).void
      end
      def initialize(message: T.unsafe(nil), response_body: T.unsafe(nil), response_headers: T.unsafe(nil), error_body: T.unsafe(nil), request_method: T.unsafe(nil), request_path: T.unsafe(nil)); end
    end

    class BadGatewayException < ServerException
      sig do
        params(
          message: T.nilable(String),
          response_body: T.nilable(String),
          response_headers: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          error_body: T.untyped,
          request_method: T.nilable(String),
          request_path: T.nilable(String)
        ).void
      end
      def initialize(message: T.unsafe(nil), response_body: T.unsafe(nil), response_headers: T.unsafe(nil), error_body: T.unsafe(nil), request_method: T.unsafe(nil), request_path: T.unsafe(nil)); end
    end

    class ServiceUnavailableException < ServerException
      sig do
        params(
          message: T.nilable(String),
          response_body: T.nilable(String),
          response_headers: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          error_body: T.untyped,
          request_method: T.nilable(String),
          request_path: T.nilable(String)
        ).void
      end
      def initialize(message: T.unsafe(nil), response_body: T.unsafe(nil), response_headers: T.unsafe(nil), error_body: T.unsafe(nil), request_method: T.unsafe(nil), request_path: T.unsafe(nil)); end
    end

    class GatewayTimeoutException < ServerException
      sig do
        params(
          message: T.nilable(String),
          response_body: T.nilable(String),
          response_headers: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          error_body: T.untyped,
          request_method: T.nilable(String),
          request_path: T.nilable(String)
        ).void
      end
      def initialize(message: T.unsafe(nil), response_body: T.unsafe(nil), response_headers: T.unsafe(nil), error_body: T.unsafe(nil), request_method: T.unsafe(nil), request_path: T.unsafe(nil)); end
    end

    class UnprocessableEntityException < ClientException
      sig do
        params(
          message: T.nilable(String),
          response_body: T.nilable(String),
          response_headers: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          error_body: T.untyped,
          request_method: T.nilable(String),
          request_path: T.nilable(String)
        ).void
      end
      def initialize(message: T.unsafe(nil), response_body: T.unsafe(nil), response_headers: T.unsafe(nil), error_body: T.unsafe(nil), request_method: T.unsafe(nil), request_path: T.unsafe(nil)); end
    end

    class TooManyRequestsException < ClientException
      sig do
        params(
          message: T.nilable(String),
          response_body: T.nilable(String),
          response_headers: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          error_body: T.untyped,
          request_method: T.nilable(String),
          request_path: T.nilable(String)
        ).void
      end
      def initialize(message: T.unsafe(nil), response_body: T.unsafe(nil), response_headers: T.unsafe(nil), error_body: T.unsafe(nil), request_method: T.unsafe(nil), request_path: T.unsafe(nil)); end
    end

    class ServerException < ApiException
    end

    class InternalServerErrorException < ServerException
      sig do
        params(
          message: T.nilable(String),
          response_body: T.nilable(String),
          response_headers: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          error_body: T.untyped,
          request_method: T.nilable(String),
          request_path: T.nilable(String)
        ).void
      end
      def initialize(message: T.unsafe(nil), response_body: T.unsafe(nil), response_headers: T.unsafe(nil), error_body: T.unsafe(nil), request_method: T.unsafe(nil), request_path: T.unsafe(nil)); end
    end

    class NetworkException < ApiException
      sig do
        params(
          message: T.nilable(String),
          request_method: T.nilable(String),
          request_path: T.nilable(String)
        ).void
      end
      def initialize(message: T.unsafe(nil), request_method: T.unsafe(nil), request_path: T.unsafe(nil)); end
    end

    class NetworkTimeoutException < NetworkException
    end

    class StreamException < NetworkException
    end

    class CancelledException < StandardError
      sig { params(message: String).void }
      def initialize(message = T.unsafe(nil)); end
    end

    class ResponseTooLargeException < ApiException
      sig { returns(Integer) }
      attr_reader :limit

      sig do
        params(
          limit: Integer,
          status_code: Integer,
          response_headers: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          request_method: T.nilable(String),
          request_path: T.nilable(String)
        ).void
      end
      def initialize(limit:, status_code: T.unsafe(nil), response_headers: T.unsafe(nil), request_method: T.unsafe(nil), request_path: T.unsafe(nil)); end
    end

    class PaginationException < ::Petstore::Client::Errors::OpenAPIException
      sig { returns(T.nilable(String)) }
      attr_reader :request_path

      sig { params(arg0: String, arg1: T.nilable(String)).void }
      def initialize(arg0, arg1 = T.unsafe(nil)); end
    end

    class SerializationException < ::Petstore::Client::Errors::OpenAPIException
      sig { returns(T.nilable(Exception)) }
      attr_reader :cause

      sig { returns(T.nilable(Integer)) }
      attr_reader :status_code

      sig { returns(T.nilable(ResponseHeaders)) }
      attr_reader :response_headers

      sig { returns(T.nilable(String)) }
      attr_reader :response_body

      sig { returns(T.nilable(String)) }
      attr_reader :request_method

      sig { returns(T.nilable(String)) }
      attr_reader :request_path

      sig { params(arg0: String, arg1: T.nilable(Exception)).void }
      def initialize(arg0, arg1 = T.unsafe(nil)); end

      sig do
        params(
          status_code: Integer,
          headers: T.nilable(ResponseHeaders),
          body: T.nilable(String),
          request_method: T.nilable(String),
          request_path: T.nilable(String)
        ).returns(SerializationException)
      end
      def with_response(status_code:, headers:, body:, request_method:, request_path:); end
    end

    class UnexpectedFailureException < ApiException
      MESSAGE_FIELD = T.let(T.unsafe(nil), T.nilable(String))

      sig do
        params(
          arg0: Integer,
          arg1: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          arg2: T.nilable(String),
          request_method: T.nilable(String),
          request_path: T.nilable(String),
          description: T.nilable(String)
        ).returns(ApiException)
      end
      def self.from_error_response(arg0, arg1, arg2, request_method: T.unsafe(nil), request_path: T.unsafe(nil), description: T.unsafe(nil)); end

      sig { returns(::Petstore::Client::Models::UnexpectedFailure) }
      def error_body; end
    end

    class MemberNotFoundException < NotFoundException
      MESSAGE_FIELD = T.let(T.unsafe(nil), T.nilable(String))

      sig do
        params(
          arg0: Integer,
          arg1: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          arg2: T.nilable(String),
          request_method: T.nilable(String),
          request_path: T.nilable(String),
          description: T.nilable(String)
        ).returns(ApiException)
      end
      def self.from_error_response(arg0, arg1, arg2, request_method: T.unsafe(nil), request_path: T.unsafe(nil), description: T.unsafe(nil)); end

      sig { returns(::Petstore::Client::Models::MemberNotFound) }
      def error_body; end
    end

    class ProjectNotFoundException < NotFoundException
      MESSAGE_FIELD = T.let(T.unsafe(nil), T.nilable(String))

      sig do
        params(
          arg0: Integer,
          arg1: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          arg2: T.nilable(String),
          request_method: T.nilable(String),
          request_path: T.nilable(String),
          description: T.nilable(String)
        ).returns(ApiException)
      end
      def self.from_error_response(arg0, arg1, arg2, request_method: T.unsafe(nil), request_path: T.unsafe(nil), description: T.unsafe(nil)); end

      sig { returns(::Petstore::Client::Models::ProjectNotFound) }
      def error_body; end
    end

    class RejectedRequestException < ClientException
      MESSAGE_FIELD = T.let(T.unsafe(nil), T.nilable(String))

      sig do
        params(
          arg0: Integer,
          arg1: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          arg2: T.nilable(String),
          request_method: T.nilable(String),
          request_path: T.nilable(String),
          description: T.nilable(String)
        ).returns(ApiException)
      end
      def self.from_error_response(arg0, arg1, arg2, request_method: T.unsafe(nil), request_path: T.unsafe(nil), description: T.unsafe(nil)); end

      sig { returns(::Petstore::Client::Models::RejectedRequest) }
      def error_body; end
    end

    class UpstreamFailureException < ServerException
      MESSAGE_FIELD = T.let(T.unsafe(nil), T.nilable(String))

      sig do
        params(
          arg0: Integer,
          arg1: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          arg2: T.nilable(String),
          request_method: T.nilable(String),
          request_path: T.nilable(String),
          description: T.nilable(String)
        ).returns(ApiException)
      end
      def self.from_error_response(arg0, arg1, arg2, request_method: T.unsafe(nil), request_path: T.unsafe(nil), description: T.unsafe(nil)); end

      sig { returns(::Petstore::Client::Models::UpstreamFailure) }
      def error_body; end
    end

    class StateConflictException < ClientException
      MESSAGE_FIELD = T.let(T.unsafe(nil), T.nilable(String))

      sig do
        params(
          arg0: Integer,
          arg1: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          arg2: T.nilable(String),
          request_method: T.nilable(String),
          request_path: T.nilable(String),
          description: T.nilable(String)
        ).returns(ApiException)
      end
      def self.from_error_response(arg0, arg1, arg2, request_method: T.unsafe(nil), request_path: T.unsafe(nil), description: T.unsafe(nil)); end

      sig { returns(::Petstore::Client::Models::StateConflict) }
      def error_body; end
    end

    class AccessRefusalException < ForbiddenException
      MESSAGE_FIELD = T.let(T.unsafe(nil), T.nilable(String))

      sig do
        params(
          arg0: Integer,
          arg1: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          arg2: T.nilable(String),
          request_method: T.nilable(String),
          request_path: T.nilable(String),
          description: T.nilable(String)
        ).returns(ApiException)
      end
      def self.from_error_response(arg0, arg1, arg2, request_method: T.unsafe(nil), request_path: T.unsafe(nil), description: T.unsafe(nil)); end

      sig { returns(::Petstore::Client::Models::AccessRefusal) }
      def error_body; end
    end

    class NotImplementedModelException < NotImplementedException
      MESSAGE_FIELD = T.let(T.unsafe(nil), T.nilable(String))

      sig do
        params(
          arg0: Integer,
          arg1: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          arg2: T.nilable(String),
          request_method: T.nilable(String),
          request_path: T.nilable(String),
          description: T.nilable(String)
        ).returns(ApiException)
      end
      def self.from_error_response(arg0, arg1, arg2, request_method: T.unsafe(nil), request_path: T.unsafe(nil), description: T.unsafe(nil)); end

      sig { returns(::Petstore::Client::Models::NotImplemented) }
      def error_body; end
    end

    class ResponseTooLargeModelException < ServiceUnavailableException
      MESSAGE_FIELD = T.let(T.unsafe(nil), T.nilable(String))

      sig do
        params(
          arg0: Integer,
          arg1: T.nilable(T.any(ResponseHeaders, T::Hash[String, String])),
          arg2: T.nilable(String),
          request_method: T.nilable(String),
          request_path: T.nilable(String),
          description: T.nilable(String)
        ).returns(ApiException)
      end
      def self.from_error_response(arg0, arg1, arg2, request_method: T.unsafe(nil), request_path: T.unsafe(nil), description: T.unsafe(nil)); end

      sig { returns(::Petstore::Client::Models::ResponseTooLarge) }
      def error_body; end
    end

    class OAuth2TokenException < ::Petstore::Client::Errors::OpenAPIException
    end

    class OAuth2ServerException < ::Petstore::Client::Errors::OpenAPIException
      sig { returns(Integer) }
      attr_reader :status_code

      sig { returns(T.nilable(String)) }
      attr_reader :code

      sig { returns(T.nilable(String)) }
      attr_reader :description

      sig { returns(T.nilable(String)) }
      attr_reader :uri

      sig { returns(String) }
      attr_reader :raw_body

      sig do
        params(
          arg0: Integer,
          arg1: T.nilable(String),
          arg2: T.nilable(String),
          arg3: T.nilable(String),
          arg4: String
        ).void
      end
      def initialize(arg0, arg1, arg2, arg3, arg4); end
    end
  end

  class ApiClient
    sig do
      params(
        arg0: T.any(Symbol, String),
        arg1: String,
        arg2: T::Hash[String, String],
        arg3: T.untyped,
        no_redirect: T::Boolean
      ).returns(ApiHttpResponse)
    end
    def send_request(arg0, arg1, arg2, arg3, no_redirect: T.unsafe(nil)); end

    sig do
      params(
        arg0: T.any(Symbol, String),
        arg1: String,
        arg2: T::Hash[String, String],
        arg3: T.untyped,
        timeout: T.nilable(Numeric),
        max_retries: T.nilable(Integer),
        idle_timeout: T.nilable(T.any(Integer, Float))
      ).returns(ApiStreamResponse)
    end
    def send_streaming(arg0, arg1, arg2, arg3, timeout: T.unsafe(nil), max_retries: T.unsafe(nil), idle_timeout: T.unsafe(nil)); end

    sig { void }
    def close; end
  end

  class SystemClock
    sig { returns(Time) }
    def now; end

    sig { returns(Float) }
    def monotonic; end

    sig { params(arg0: T.any(Integer, Float, Rational)).void }
    def sleep(arg0); end
  end

  sig { params(arg0: T.untyped).returns(T.untyped) }
  def self.clock_of(arg0); end

  class DefaultApiClient < ApiClient
    EXTRA_SENSITIVE_HEADER_NAMES = T.let(T.unsafe(nil), T::Array[String])
    IDEMPOTENT_METHODS = T.let(T.unsafe(nil), T::Array[String])
    SAFE_METHODS = T.let(T.unsafe(nil), T::Array[String])
    FILE_MEDIA_TYPES = T.let(T.unsafe(nil), T::Hash[String, String])
    STANDARD_METHODS = T.let(T.unsafe(nil), T::Array[Symbol])
    RETRYABLE_STATUS_CODES = T.let(T.unsafe(nil), T::Array[Integer])
    RETRY_BASE_DELAY_S = T.let(T.unsafe(nil), Float)
    RETRY_MAX_DELAY_S = T.let(T.unsafe(nil), Float)
    RETRY_JITTER = T.let(T.unsafe(nil), Float)
    RETRY_AFTER_CAP_S = T.let(T.unsafe(nil), Float)
    HTTP_MONTH = T.let(T.unsafe(nil), Regexp)
    HTTP_TIME = T.let(T.unsafe(nil), Regexp)
    HTTP_DATES = T.let(T.unsafe(nil), T::Array[Regexp])
    STREAM_ENCODINGS = T.let(T.unsafe(nil), String)
    STREAM_READ_TIMEOUT_S = T.let(T.unsafe(nil), Integer)
    DECODE_INPUT_SLICE = T.let(T.unsafe(nil), Integer)

    class StreamSpec
      sig { returns(T.nilable(T.any(Integer, Float))) }
      attr_reader :idle_ms

      sig { params(arg0: T.nilable(T.any(Integer, Float))).void }
      def initialize(arg0); end
    end

    module HeadSignal
      RAW_HEAD_KEY = T.let(T.unsafe(nil), Symbol)

      sig do
        params(
          arg0: T.untyped,
          arg1: T.untyped,
          blk: T.nilable(T.proc.params(arg0: T.untyped).returns(T.untyped))
        ).returns(T.untyped)
      end
      def request(arg0, arg1 = T.unsafe(nil), &blk); end
    end

    module StrictEof
      sig do
        params(
          arg0: T.untyped,
          blk: T.nilable(T.proc.params(arg0: T.untyped).returns(T.untyped))
        ).returns(T.untyped)
      end
      def connection_for(arg0, &blk); end
    end

    module QueryParamsEncoder
      RAW_QUERY_KEY = T.let(T.unsafe(nil), String)

      sig { params(arg0: T.untyped).returns(T.nilable(String)) }
      def self.encode(arg0); end

      sig { params(arg0: T.nilable(String)).returns(T.untyped) }
      def self.decode(arg0); end
    end

    sig { returns(T.untyped) }
    attr_reader :clock

    sig { returns(T::Boolean) }
    def jitter; end

    sig { params(arg0: T.any(Symbol, String), arg1: T::Array[String]).returns(T.nilable(String)) }
    def idempotency_header_for(arg0, arg1 = T.unsafe(nil)); end

    sig { params(arg0: T::Array[String]).returns(T.nilable(String)) }
    def attempt_header_for(arg0 = T.unsafe(nil)); end

    sig { params(arg0: T::Array[String]).returns(T::Boolean) }
    def compresses_requests?(arg0 = T.unsafe(nil)); end

    sig { params(arg0: T::Hash[String, String], arg1: T::Array[String]).returns(T::Hash[String, String]) }
    def self.without_headers(arg0, arg1); end

    sig do
      params(
        arg0: T::Hash[String, String],
        arg1: T.untyped
      ).returns([T::Hash[String, String], T.any(String, BodySource)])
    end
    def write_multipart(arg0, arg1); end

    sig { params(arg0: T.nilable(TransportOptions), clock: T.untyped).void }
    def initialize(arg0 = T.unsafe(nil), clock: T.unsafe(nil)); end

    sig do
      params(
        arg0: T.any(Symbol, String),
        arg1: String,
        arg2: T::Hash[String, String],
        arg3: T.untyped,
        no_redirect: T::Boolean,
        retry_headers: T.nilable(T.proc.returns(T::Hash[String, String])),
        no_default_headers: T::Boolean,
        timeout: T.nilable(T.any(Numeric, FalseClass)),
        max_retries: T.nilable(Integer),
        cancellation_token: T.nilable(CancellationToken),
        on_retry: T.nilable(T.proc.params(arg0: RetryInfo).returns(T.untyped)),
        omit_default_headers: T::Array[String],
        plain_body: T.nilable(T.proc.returns(String)),
        should_retry: T.nilable(T.proc.params(arg0: RetryInfo, arg1: T::Boolean).returns(T::Boolean))
      ).returns(ApiHttpResponse)
    end
    def send_request(arg0, arg1, arg2, arg3, no_redirect: T.unsafe(nil), retry_headers: T.unsafe(nil), no_default_headers: T.unsafe(nil), timeout: T.unsafe(nil), max_retries: T.unsafe(nil), cancellation_token: T.unsafe(nil), on_retry: T.unsafe(nil), omit_default_headers: T.unsafe(nil), plain_body: T.unsafe(nil), should_retry: T.unsafe(nil)); end

    sig do
      params(
        arg0: T.any(Symbol, String),
        arg1: String,
        arg2: T::Hash[String, String],
        arg3: T.untyped,
        no_redirect: T::Boolean,
        retry_headers: T.nilable(T.proc.returns(T::Hash[String, String])),
        no_default_headers: T::Boolean,
        timeout: T.nilable(T.any(Numeric, FalseClass)),
        max_retries: T.nilable(Integer),
        idle_timeout: T.nilable(T.any(Integer, Float)),
        on_retry: T.nilable(T.proc.params(arg0: RetryInfo).returns(T.untyped)),
        omit_default_headers: T::Array[String],
        plain_body: T.nilable(T.proc.returns(String)),
        should_retry: T.nilable(T.proc.params(arg0: RetryInfo, arg1: T::Boolean).returns(T::Boolean))
      ).returns(ApiStreamResponse)
    end
    def send_streaming(arg0, arg1, arg2, arg3, no_redirect: T.unsafe(nil), retry_headers: T.unsafe(nil), no_default_headers: T.unsafe(nil), timeout: T.unsafe(nil), max_retries: T.unsafe(nil), idle_timeout: T.unsafe(nil), on_retry: T.unsafe(nil), omit_default_headers: T.unsafe(nil), plain_body: T.unsafe(nil), should_retry: T.unsafe(nil)); end

    sig do
      type_parameters(:T).params(
        arg0: T.nilable(CancellationToken),
        blk: T.proc.returns(T.type_parameter(:T))
      ).returns(T.type_parameter(:T))
    end
    def with_client_cancellation(arg0 = T.unsafe(nil), &blk); end

    sig { params(arg0: T::Hash[Symbol, T.untyped], arg1: Float, arg2: Integer).returns(T::Hash[Symbol, T.untyped]) }
    def remaining_call_options(arg0, arg1, arg2); end

    sig { void }
    def close; end

    sig { returns(String) }
    def self.supported_encodings; end

    sig { params(arg0: String).returns(T.nilable(URI::Generic)) }
    def self.safe_parse_uri(arg0); end

    sig { params(arg0: String, arg1: String).returns(T::Boolean) }
    def self.same_origin?(arg0, arg1); end

    sig { params(arg0: URI::Generic).returns(Integer) }
    def self.effective_port(arg0); end

    sig { params(arg0: T.nilable(String), arg1: Time).returns(T.nilable(Float)) }
    def self.retry_after_seconds(arg0, arg1); end

    sig { params(arg0: Integer, arg1: T.nilable(String)).returns(T::Boolean) }
    def self.should_retry?(arg0, arg1); end

    sig { params(arg0: T.nilable(String)).returns(T.nilable(Float)) }
    def self.retry_after_ms_seconds(arg0); end
  end

  class ValueSerializer
    sig { params(arg0: T.untyped, arg1: Symbol, arg2: String, collection_format: T.nilable(Symbol)).returns(T.untyped) }
    def self.serialize(arg0, arg1, arg2, collection_format: T.unsafe(nil)); end

    sig do
      params(
        arg0: String,
        arg1: T.untyped,
        arg2: Symbol,
        arg3: String,
        arg4: T.nilable(Symbol),
        arg5: T.nilable(String),
        arg6: T::Boolean
      ).returns(T.untyped)
    end
    def self.serialize_styled(arg0, arg1, arg2, arg3, arg4, arg5, arg6); end

    sig { params(arg0: String, arg1: T.untyped).returns(T::Hash[String, String]) }
    def self.serialize_deep_object(arg0, arg1); end

    sig do
      params(
        arg0: String,
        arg1: T.untyped,
        arg2: String,
        arg3: T.nilable(Symbol),
        arg4: T.nilable(String),
        arg5: T::Boolean,
        arg6: T::Boolean
      ).returns(T::Hash[String, T.untyped])
    end
    def self.query_entries(arg0, arg1, arg2, arg3, arg4, arg5, arg6); end

    sig { params(arg0: T::Hash[T.untyped, T.untyped]).returns(T::Array[[T.untyped, T.untyped]]) }
    def self.wire_entries(arg0); end

    sig do
      params(
        arg0: String,
        arg1: T.untyped,
        arg2: T::Hash[String, String],
        arg3: T::Array[String]
      ).returns(T::Hash[String, T.untyped])
    end
    def self.serialize_query_string(arg0, arg1, arg2, arg3); end

    sig { params(arg0: String, arg1: String, arg2: T.untyped, arg3: T.nilable(String)).returns(T.untyped) }
    def self.query_string_value(arg0, arg1, arg2, arg3); end

    sig { params(arg0: T.nilable(String)).returns(String) }
    def self.encode_query_allowing_reserved(arg0); end

    sig { params(arg0: T.untyped, arg1: T::Boolean).returns(T.untyped) }
    def self.maybe_allow_reserved(arg0, arg1); end

    sig do
      params(
        arg0: T.untyped,
        arg1: T.nilable(String),
        arg2: T::Array[[String, String]],
        arg3: T.nilable(NestedEncoding)
      ).returns(T.untyped)
    end
    def self.encoded_part(arg0, arg1, arg2, arg3 = T.unsafe(nil)); end

    sig { params(arg0: String, arg1: T.nilable(String), arg2: T::Array[String]).returns(T.nilable(String)) }
    def self.part_content_type(arg0, arg1, arg2); end

    sig do
      params(
        arg0: String,
        arg1: T::Array[[String, String]],
        args: [String, T.nilable(String)]
      ).returns(T::Array[[String, String]])
    end
    def self.part_headers(arg0, arg1, *args); end

    sig { params(str: String).returns(String) }
    def self.encode_path_segment(str); end

    sig { params(arg0: T.nilable(String)).returns(String) }
    def self.encode_content_cookie(arg0); end

    sig { params(arg0: String, arg1: T.untyped, arg2: T::Boolean).returns(String) }
    def self.cookie_pairs(arg0, arg1, arg2); end

    sig { params(arg0: String).returns(String) }
    def self.allow_reserved_in_path(arg0); end

    PRESERVE_ENCODED = T.let(T.unsafe(nil), T::Hash[String, String])
    RESERVED_PRESERVED = T.let(T.unsafe(nil), T::Hash[String, String])
    COOKIE_OCTETS = T.let(T.unsafe(nil), Regexp)

    class AllowReservedValue
      sig { returns(T.untyped) }
      attr_reader :value

      sig { params(arg0: T.untyped).void }
      def initialize(arg0); end
    end

    class ExplodedFields
      sig { returns(T::Hash[String, T.untyped]) }
      attr_reader :fields

      sig { params(arg0: T::Hash[String, T.untyped]).void }
      def initialize(arg0); end
    end

    class PartEncoding
      sig { returns(T.nilable(String)) }
      attr_reader :content_type

      sig { returns(T::Hash[String, String]) }
      attr_reader :headers

      sig { returns(T.nilable(NestedEncoding)) }
      attr_reader :nested

      sig { params(arg0: T.nilable(String), arg1: T::Hash[String, String], arg2: T.nilable(NestedEncoding)).void }
      def initialize(arg0, arg1, arg2 = T.unsafe(nil)); end
    end

    class NestedEncoding
      sig { returns(T::Hash[String, PartEncoding]) }
      attr_reader :named

      sig { returns(T::Array[PartEncoding]) }
      attr_reader :prefix

      sig { returns(T.nilable(PartEncoding)) }
      attr_reader :item

      sig do
        params(
          arg0: T::Hash[String, PartEncoding],
          arg1: T::Array[PartEncoding],
          arg2: T.nilable(PartEncoding)
        ).void
      end
      def initialize(arg0, arg1, arg2); end
    end

    class OrderedParts
      sig { returns(T::Array[T.untyped]) }
      attr_reader :parts

      sig { params(arg0: T::Array[T.untyped]).void }
      def initialize(arg0); end
    end

    sig do
      params(
        arg0: T::Array[T.untyped],
        arg1: T::Array[PartEncoding],
        arg2: T.nilable(PartEncoding)
      ).returns(OrderedParts)
    end
    def self.ordered_parts(arg0, arg1, arg2); end

    sig do
      params(
        arg0: T.nilable(String),
        arg1: T::Array[[String, String]],
        arg2: T.nilable(NestedEncoding)
      ).returns(PartEncoding)
    end
    def self.part_encoding(arg0, arg1, arg2 = T.unsafe(nil)); end

    sig do
      params(
        arg0: T::Hash[String, PartEncoding],
        arg1: T::Array[PartEncoding],
        arg2: T.nilable(PartEncoding)
      ).returns(NestedEncoding)
    end
    def self.nested_encoding(arg0, arg1, arg2); end

    class EncodedPart
      sig { returns(T.untyped) }
      attr_reader :value

      sig { returns(T.nilable(String)) }
      attr_reader :content_type

      sig { returns(T::Hash[String, String]) }
      attr_reader :headers

      sig { returns(T.nilable(NestedEncoding)) }
      attr_reader :nested

      sig do
        params(
          arg0: T.untyped,
          arg1: T.nilable(String),
          arg2: T::Hash[String, String],
          arg3: T.nilable(NestedEncoding)
        ).void
      end
      def initialize(arg0, arg1, arg2, arg3 = T.unsafe(nil)); end
    end
  end

  class ObjectSerializer
    DEFAULT_DATETIME_FORMAT = T.let(T.unsafe(nil), String)
    RFC3339_DATETIME_REGEX = T.let(T.unsafe(nil), Regexp)
    FULL_DATE_REGEX = T.let(T.unsafe(nil), Regexp)
    PARTIAL_TIME_REGEX = T.let(T.unsafe(nil), Regexp)
    PLAIN_PATH_NAME = T.let(T.unsafe(nil), Regexp)
    MAX_JSON_DEPTH = T.let(T.unsafe(nil), Integer)
    EXACT_NUMBER_TOKEN = T.let(T.unsafe(nil), String)
    EXACT_NUMBER_PREFIX = T.let(T.unsafe(nil), String)
    WRITTEN_SCALE = T.let(T.unsafe(nil), ObjectSpace::WeakMap)

    module ScaledDecimal
      sig { params(arg0: String).returns(BigDecimal) }
      def self.try_convert(arg0); end
    end

    sig { params(arg0: String).returns(BigDecimal) }
    def self.scaled_decimal(arg0); end

    PROTOBUF_DURATION_REGEX = T.let(T.unsafe(nil), Regexp)
    PROTOBUF_DURATION_MAX_SECONDS = T.let(T.unsafe(nil), Integer)
    UUID_REGEX = T.let(T.unsafe(nil), Regexp)
    PLAIN_DECIMAL_REGEX = T.let(T.unsafe(nil), Regexp)
    INT64_RANGE = T.let(T.unsafe(nil), T::Range[Integer])

    sig { params(arg0: T.untyped).returns(String) }
    def self.stringify(arg0); end

    sig { params(arg0: T.nilable(String)).returns(T.nilable(String)) }
    def self.encode_base64_param(arg0); end

    sig { params(arg0: T.untyped, arg1: T.nilable(T::Hash[String, T.untyped])).returns(String) }
    def self.serialize(arg0, arg1 = T.unsafe(nil)); end

    sig { params(arg0: T.untyped).returns(String) }
    def self.serialize_json_value(arg0); end

    sig { params(arg0: T.untyped, arg1: String).returns(T.untyped) }
    def self.encode_oneof_body(arg0, arg1); end

    sig { params(arg0: String, symbolize_names: T::Boolean, decimal: T::Boolean).returns(T.untyped) }
    def self.parse_json(arg0, symbolize_names: T.unsafe(nil), decimal: T.unsafe(nil)); end

    sig { params(arg0: BigDecimal).returns(String) }
    def self.decimal_to_plain(arg0); end

    sig { params(arg0: IPAddr).returns(String) }
    def self.ip_to_text(arg0); end

    sig { params(arg0: T.untyped, arg1: T.nilable(Symbol)).returns(IPAddr) }
    def self.parse_ip(arg0, arg1 = T.unsafe(nil)); end

    sig { params(arg0: IPAddr, arg1: T.nilable(Symbol)).returns(IPAddr) }
    def self.check_ip_family(arg0, arg1); end

    sig { params(arg0: T.untyped).returns(BigDecimal) }
    def self.parse_decimal_string(arg0); end

    IPV4_REGEX = T.let(T.unsafe(nil), Regexp)
    IPV6_REGEX = T.let(T.unsafe(nil), Regexp)

    sig { params(arg0: T.untyped, arg1: String).returns(T.untyped) }
    def self.deserialize(arg0, arg1); end

    sig { params(arg0: T.untyped).returns(String) }
    def self.to_path_value(arg0); end

    sig { params(arg0: T.untyped, arg1: T.nilable(Symbol)).returns(T.untyped) }
    def self.to_query_value(arg0, arg1 = T.unsafe(nil)); end

    sig { params(arg0: T.untyped).returns(String) }
    def self.to_header_value(arg0); end

    sig { params(arg0: T.untyped).returns(String) }
    def self.to_cookie_value(arg0); end

    sig { params(arg0: T.untyped).returns(String) }
    def self.to_form_value(arg0); end

    sig { params(arg0: T.untyped, arg1: String).returns(T.untyped) }
    def self.convert_element(arg0, arg1); end

    sig { params(arg0: String).returns(T::Boolean) }
    def self.model_type?(arg0); end

    sig { params(arg0: T.untyped, arg1: String).returns(T.untyped) }
    def self.convert_to_type(arg0, arg1); end

    sig { params(arg0: T::Array[T.untyped]).returns(T::Array[T.untyped]) }
    def self.sort_scalar_set(arg0); end

    sig { params(arg0: T.untyped, arg1: T.nilable(String)).returns(T.untyped) }
    def self.apply_format_on_deserialize(arg0, arg1); end

    sig { params(arg0: T.untyped, arg1: T.nilable(String)).returns(T.untyped) }
    def self.apply_format_on_serialize(arg0, arg1); end

    sig { params(arg0: T.untyped).returns(String) }
    def self.validate_uuid(arg0); end

    sig { params(arg0: T.nilable(Integer)).returns(T.nilable(Integer)) }
    def self.validate_int32(arg0); end

    URI_REGEX = T.let(T.unsafe(nil), Regexp)

    sig { params(arg0: T.untyped).returns(String) }
    def self.validate_uri(arg0); end

    sig { params(arg0: T.untyped).returns(String) }
    def self.encode_byte(arg0); end

    sig { params(arg0: T.untyped).returns(String) }
    def self.decode_byte(arg0); end

    sig { params(arg0: String).returns(Time) }
    def self.parse_date_time(arg0); end

    sig { params(arg0: String).returns(Date) }
    def self.parse_date(arg0); end

    sig { params(arg0: String).returns(Tod::TimeOfDay) }
    def self.parse_time_of_day(arg0); end

    sig { params(arg0: Tod::TimeOfDay).returns(String) }
    def self.format_time_of_day(arg0); end

    sig { params(arg0: ISO8601::Duration).returns(String) }
    def self.duration_to_protobuf_json(arg0); end

    sig { params(arg0: String).returns(ISO8601::Duration) }
    def self.duration_from_protobuf_json(arg0); end
  end

  class TraceContextUtil
    sig { params(arg0: T::Hash[String, String]).void }
    def self.inject_trace_context(arg0); end
  end

  module ConstraintValidator
    ALLOWANCE_LABEL_PATTERN = T.let(T.unsafe(nil), T.nilable(Regexp))
    ALLOWANCE_BADGE_CODE_PATTERN = T.let(T.unsafe(nil), T.nilable(Regexp))
    PET_NICKNAME_PATTERN = T.let(T.unsafe(nil), T.nilable(Regexp))
    PET_WITH_OWNER_NICKNAME_PATTERN = T.let(T.unsafe(nil), T.nilable(Regexp))

    sig { params(arg0: T.untyped).void }
    def self.validate(arg0); end
  end

  class HeaderSelector
    JSON_MIME_PATTERN = T.let(T.unsafe(nil), Regexp)

    sig { params(arg0: T::Array[String], arg1: String, arg2: T::Boolean).returns(T::Hash[String, String]) }
    def select_headers(arg0, arg1, arg2); end

    sig { params(arg0: T.nilable(String)).returns(T::Boolean) }
    def json_mime?(arg0); end
  end

  module Auth
    class Authenticator
      sig { returns(String) }
      def host; end

      sig { returns(T::Hash[String, String]) }
      def auth_headers; end

      sig { returns(T::Hash[String, String]) }
      def query_params; end

      sig { returns(T::Hash[String, String]) }
      def cookie_params; end
    end

    class AuthenticationChallenge
      TOKEN = T.let(T.unsafe(nil), Regexp)
      TOKEN68 = T.let(T.unsafe(nil), Regexp)

      sig { returns(String) }
      attr_reader :scheme

      sig { returns(T.nilable(String)) }
      attr_reader :realm

      sig { returns(T.nilable(String)) }
      attr_reader :error

      sig { returns(T.nilable(String)) }
      attr_reader :error_description

      sig { returns(T.nilable(String)) }
      attr_reader :scope

      sig { returns(T.nilable(String)) }
      attr_reader :acr_values

      sig { returns(T.nilable(Integer)) }
      attr_reader :max_age

      sig { returns(T::Hash[String, String]) }
      attr_reader :parameters

      sig { returns(String) }
      attr_reader :raw_header

      sig do
        params(
          scheme: String,
          realm: T.nilable(String),
          error: T.nilable(String),
          error_description: T.nilable(String),
          scope: T.nilable(String),
          acr_values: T.nilable(String),
          max_age: T.nilable(Integer),
          parameters: T::Hash[String, String],
          raw_header: String
        ).void
      end
      def initialize(scheme:, realm: T.unsafe(nil), error: T.unsafe(nil), error_description: T.unsafe(nil), scope: T.unsafe(nil), acr_values: T.unsafe(nil), max_age: T.unsafe(nil), parameters: T.unsafe(nil), raw_header: T.unsafe(nil)); end

      sig { params(arg0: String).returns(T::Array[AuthenticationChallenge]) }
      def self.parse(arg0); end

      sig { returns(String) }
      def inspect; end

      sig { returns(String) }
      def to_s; end
    end

    class AuthServerClient
      FORM_KEY_ORDER = T.let(T.unsafe(nil), T::Array[String])

      sig { params(arg0: ApiClient).void }
      def initialize(arg0); end

      sig { params(arg0: String, arg1: T::Hash[String, String]).returns(T::Hash[String, T.untyped]) }
      def post_form(arg0, arg1); end
    end

    class ChallengeResponder
      class Answer < Data
        sig { returns(Integer) }
        attr_reader :run

        sig { returns(T::Boolean) }
        attr_reader :given

        sig { returns(T.nilable(StandardError)) }
        attr_reader :failure

        sig { params(run: Integer, given: T::Boolean, failure: T.nilable(StandardError)).returns(Answer) }
        def self.new(run:, given:, failure:); end
      end

      sig { returns(T.nilable(Authenticator)) }
      attr_reader :given

      sig { returns(Integer) }
      attr_reader :runs

      sig { void }
      def initialize; end

      sig do
        params(
          arg0: T.nilable(T.proc.params(arg0: AuthenticationChallenge, arg1: CallInfo, arg2: AuthServerClient).returns(T.nilable(Authenticator)))
        ).void
      end
      def callback=(arg0); end

      sig { returns(T::Boolean) }
      def active?; end

      sig { params(arg0: Authenticator).void }
      def forget(arg0); end

      sig { params(arg0: String).returns(T.nilable(AuthenticationChallenge)) }
      def to_answer(arg0); end

      sig do
        params(
          arg0: AuthenticationChallenge,
          arg1: CallInfo,
          arg2: AuthServerClient,
          arg3: Integer
        ).returns(T::Boolean)
      end
      def answer(arg0, arg1, arg2, arg3); end
    end

    class BaseAuthenticator < Authenticator
      ENV_PREFIX = T.let(T.unsafe(nil), String)

      sig { void }
      def initialize; end

      sig do
        params(
          arg0: T.nilable(T.proc.params(arg0: AuthenticationChallenge, arg1: CallInfo, arg2: AuthServerClient).returns(T.nilable(Authenticator)))
        ).void
      end
      def challenge_callback=(arg0); end

      sig { returns(T::Hash[String, String]) }
      def query_params; end

      sig { returns(T::Hash[String, String]) }
      def cookie_params; end
    end

    module HttpAwareAuthenticator
      sig { params(arg0: ApiClient).void }
      def api_client=(arg0); end

      sig { void }
      def invalidate_access_token; end

      sig { params(arg0: String).void }
      def invalidate_refused_token(arg0); end
    end

    class AllOfAuthenticator < Authenticator
      sig { params(arg0: T::Array[Authenticator]).returns(Authenticator) }
      def self.of(arg0); end

      sig { params(arg0: T::Array[Authenticator]).void }
      def initialize(arg0); end
    end

    class AllOfHttpAwareAuthenticator < AllOfAuthenticator
      include HttpAwareAuthenticator

      sig { params(arg0: ApiClient).void }
      def api_client=(arg0); end

      sig { void }
      def invalidate_access_token; end

      sig { params(arg0: String).void }
      def invalidate_refused_token(arg0); end
    end

    module ApiKeyLocation
      HEADER = T.let(T.unsafe(nil), Symbol)
      QUERY = T.let(T.unsafe(nil), Symbol)
      COOKIE = T.let(T.unsafe(nil), Symbol)
    end

    class BasicAuthenticator < BaseAuthenticator
      sig do
        params(
          arg0: String,
          arg1: T.nilable(String),
          arg2: T.nilable(T.any(String, SecretString)),
          env: T.untyped,
          username_env: String,
          password_env: String
        ).void
      end
      def initialize(arg0, arg1 = T.unsafe(nil), arg2 = T.unsafe(nil), env: T.unsafe(nil), username_env: T.unsafe(nil), password_env: T.unsafe(nil)); end

      sig { returns(String) }
      def inspect; end

      sig { returns(String) }
      def to_s; end
    end

    class DigestAuthenticator < BaseAuthenticator
      HASHES = T.let(T.unsafe(nil), T::Hash[String, T.class_of(Digest::Base)])

      sig { params(cnonce_source: T.proc.returns(String)).returns(T.proc.returns(String)) }
      attr_writer :cnonce_source

      sig do
        params(
          arg0: String,
          arg1: T.nilable(String),
          arg2: T.nilable(String),
          env: T.untyped,
          username_env: String,
          password_env: String
        ).void
      end
      def initialize(arg0, arg1 = T.unsafe(nil), arg2 = T.unsafe(nil), env: T.unsafe(nil), username_env: T.unsafe(nil), password_env: T.unsafe(nil)); end

      sig { returns(String) }
      def inspect; end

      sig { returns(String) }
      def to_s; end

      sig { returns(T::Hash[String, String]) }
      def auth_headers; end

      sig { params(arg0: T.any(String, Symbol), arg1: String).returns(T.nilable(String)) }
      def authorization(arg0, arg1); end

      sig { params(arg0: T.any(String, T::Array[String])).returns(T::Boolean) }
      def accept_challenge(arg0); end
    end

    class BearerAuthenticator < BaseAuthenticator
      sig do
        params(
          arg0: String,
          arg1: T.nilable(T.any(String, SecretString)),
          token_provider: T.nilable(T.proc.returns(String)),
          env: T.untyped,
          token_env: String
        ).void
      end
      def initialize(arg0, arg1 = T.unsafe(nil), token_provider: T.unsafe(nil), env: T.unsafe(nil), token_env: T.unsafe(nil)); end

      sig { returns(String) }
      def inspect; end

      sig { returns(String) }
      def to_s; end

      sig { returns(T::Hash[String, String]) }
      def auth_headers; end
    end

    class ApiKeyAuthenticator < BaseAuthenticator
      sig do
        params(
          arg0: String,
          arg1: String,
          arg2: T.nilable(T.any(String, SecretString)),
          arg3: Symbol,
          api_key_provider: T.nilable(T.proc.returns(T.nilable(String))),
          env: T.untyped,
          api_key_env: String
        ).void
      end
      def initialize(arg0, arg1, arg2, arg3, api_key_provider: T.unsafe(nil), env: T.unsafe(nil), api_key_env: T.unsafe(nil)); end

      sig { returns(String) }
      def inspect; end

      sig { returns(String) }
      def to_s; end
    end

    module OAuth
      module ClientAuthMethod
        BODY = T.let(T.unsafe(nil), Symbol)
        BASIC = T.let(T.unsafe(nil), Symbol)

        sig do
          params(
            arg0: String,
            arg1: String,
            arg2: Symbol
          ).returns([T::Hash[String, String], T::Hash[String, String]])
        end
        def self.credentials(arg0, arg1, arg2); end
      end

      class OAuth2ClientCredentialsAuthenticator < BaseAuthenticator
        include HttpAwareAuthenticator

        sig do
          params(
            arg0: String,
            arg1: String,
            arg2: String,
            arg3: String,
            arg4: T::Array[String],
            client_auth_method: Symbol
          ).void
        end
        def initialize(arg0, arg1, arg2, arg3, arg4, client_auth_method: T.unsafe(nil)); end

        sig { params(arg0: ApiClient).void }
        def api_client=(arg0); end

        sig { params(arg0: T::Hash[String, String]).void }
        def token_params=(arg0); end

        sig { params(arg0: T.nilable(T.proc.params(arg0: OAuth2Token).returns(T.untyped))).void }
        def token_listener=(arg0); end

        sig { params(arg0: OAuth2Token).void }
        def restore_token(arg0); end

        sig { params(arg0: String).void }
        def revoke_token(arg0); end

        sig { void }
        def invalidate_access_token; end

        sig { params(arg0: String).void }
        def invalidate_refused_token(arg0); end

        sig { params(arg0: T::Array[String]).returns(T.self_type) }
        def with_scopes(arg0); end
      end

      class OAuth2PasswordAuthenticator < BaseAuthenticator
        include HttpAwareAuthenticator

        sig do
          params(
            arg0: String,
            arg1: String,
            arg2: String,
            arg3: String,
            arg4: String,
            arg5: String,
            arg6: T::Array[String],
            refresh_url: T.nilable(String),
            client_auth_method: Symbol
          ).void
        end
        def initialize(arg0, arg1, arg2, arg3, arg4, arg5, arg6, refresh_url: T.unsafe(nil), client_auth_method: T.unsafe(nil)); end

        sig { params(arg0: ApiClient).void }
        def api_client=(arg0); end

        sig { params(arg0: T::Hash[String, String]).void }
        def token_params=(arg0); end

        sig { params(arg0: T.nilable(T.proc.params(arg0: OAuth2Token).returns(T.untyped))).void }
        def token_listener=(arg0); end

        sig { params(arg0: OAuth2Token).void }
        def restore_token(arg0); end

        sig { params(arg0: String).void }
        def revoke_token(arg0); end

        sig { void }
        def invalidate_access_token; end

        sig { params(arg0: String).void }
        def invalidate_refused_token(arg0); end

        sig { params(arg0: T::Array[String]).returns(T.self_type) }
        def with_scopes(arg0); end
      end

      class OAuth2AuthorizationCodeAuthenticator < BaseAuthenticator
        include HttpAwareAuthenticator

        sig do
          params(
            arg0: String,
            arg1: String,
            arg2: String,
            arg3: String,
            arg4: String,
            arg5: String,
            arg6: T::Array[String],
            refresh_url: T.nilable(String),
            token_manager: T.nilable(OAuth2TokenManager),
            pkce_verifier: T.nilable(String)
          ).void
        end
        def initialize(arg0, arg1, arg2, arg3, arg4, arg5, arg6, refresh_url: T.unsafe(nil), token_manager: T.unsafe(nil), pkce_verifier: T.unsafe(nil)); end

        sig { returns(OAuth2TokenManager) }
        attr_reader :token_manager

        sig { returns(T.nilable(String)) }
        attr_reader :pkce_verifier

        sig { params(arg0: ApiClient).void }
        def api_client=(arg0); end

        sig { params(arg0: T::Hash[String, String]).void }
        def token_params=(arg0); end

        sig { params(arg0: T.nilable(T.proc.params(arg0: OAuth2Token).returns(T.untyped))).void }
        def token_listener=(arg0); end

        sig { params(arg0: OAuth2Token).void }
        def restore_token(arg0); end

        sig { params(arg0: String).void }
        def revoke_token(arg0); end

        sig { void }
        def invalidate_access_token; end

        sig { params(arg0: String).void }
        def invalidate_refused_token(arg0); end

        sig { params(arg0: T.nilable(String)).returns(String) }
        def build_authorization_url(arg0 = T.unsafe(nil)); end

        sig { params(arg0: String).void }
        def exchange_code(arg0); end

        sig { params(arg0: String, blk: T.nilable(T.proc.params(arg0: T.nilable(String)).void)).void }
        def exchange_code_checking_id_token(arg0, &blk); end
      end

      class OAuth2ImplicitAuthenticator < BaseAuthenticator
        include HttpAwareAuthenticator

        sig { params(arg0: String, arg1: String, arg2: String, arg3: T::Array[String]).void }
        def initialize(arg0, arg1, arg2, arg3); end

        sig { params(arg0: ApiClient).void }
        def api_client=(arg0); end

        sig { params(arg0: T.nilable(String)).returns(String) }
        def build_authorization_url(arg0 = T.unsafe(nil)); end

        sig { params(arg0: String).void }
        def access_token=(arg0); end
      end

      class DeviceAuthorization < Data
        sig { returns(String) }
        attr_reader :device_code

        sig { returns(String) }
        attr_reader :user_code

        sig { returns(String) }
        attr_reader :verification_uri

        sig { returns(T.nilable(String)) }
        attr_reader :verification_uri_complete

        sig { returns(Integer) }
        attr_reader :expires_in

        sig { returns(Integer) }
        attr_reader :interval

        sig do
          params(
            device_code: String,
            user_code: String,
            verification_uri: String,
            verification_uri_complete: T.nilable(String),
            expires_in: Integer,
            interval: Integer
          ).returns(DeviceAuthorization)
        end
        def self.new(device_code:, user_code:, verification_uri:, verification_uri_complete:, expires_in:, interval:); end
      end

      class OAuth2DeviceAuthorizationAuthenticator < BaseAuthenticator
        include HttpAwareAuthenticator
        DEVICE_CODE_GRANT_TYPE = T.let(T.unsafe(nil), String)
        DEFAULT_INTERVAL_S = T.let(T.unsafe(nil), Integer)
        SLOW_DOWN_S = T.let(T.unsafe(nil), Integer)

        sig do
          params(
            arg0: String,
            arg1: String,
            arg2: String,
            arg3: String,
            arg4: T::Array[String],
            refresh_url: T.nilable(String)
          ).void
        end
        def initialize(arg0, arg1, arg2, arg3, arg4, refresh_url: T.unsafe(nil)); end

        sig { params(arg0: ApiClient).void }
        def api_client=(arg0); end

        sig { params(arg0: T::Hash[String, String]).void }
        def token_params=(arg0); end

        sig { params(arg0: T.nilable(T.proc.params(arg0: OAuth2Token).returns(T.untyped))).void }
        def token_listener=(arg0); end

        sig { params(arg0: OAuth2Token).void }
        def restore_token(arg0); end

        sig { params(arg0: String).void }
        def revoke_token(arg0); end

        sig { void }
        def invalidate_access_token; end

        sig { params(arg0: String).void }
        def invalidate_refused_token(arg0); end

        sig { returns(DeviceAuthorization) }
        def request_device_authorization; end

        sig { params(arg0: DeviceAuthorization, cancellation_token: T.nilable(CancellationToken)).void }
        def poll_for_token(arg0, cancellation_token: T.unsafe(nil)); end
      end

      class OpenIdConnectAuthenticator < BaseAuthenticator
        include HttpAwareAuthenticator
        DEFAULT_DISCOVERY_MAX_AGE_SECONDS = T.let(T.unsafe(nil), Integer)
        MAX_DISCOVERY_MAX_AGE_SECONDS = T.let(T.unsafe(nil), Integer)
        ID_TOKEN_CLOCK_SKEW_SECONDS = T.let(T.unsafe(nil), Integer)

        sig do
          params(
            arg0: String,
            arg1: String,
            arg2: String,
            arg3: String,
            arg4: String,
            arg5: T::Array[String]
          ).void
        end
        def initialize(arg0, arg1, arg2, arg3, arg4, arg5); end

        sig { params(api_client: T.nilable(ApiClient)).returns(T.nilable(ApiClient)) }
        attr_writer :api_client

        sig { params(arg0: T.nilable(String)).returns(String) }
        def build_authorization_url(arg0 = T.unsafe(nil)); end

        sig { params(arg0: String).void }
        def exchange_code(arg0); end

        sig { params(arg0: T::Hash[String, String]).void }
        def token_params=(arg0); end

        sig { params(arg0: T.nilable(T.proc.params(arg0: OAuth2Token).returns(T.untyped))).void }
        def token_listener=(arg0); end

        sig { params(arg0: OAuth2Token).void }
        def restore_token(arg0); end

        sig { params(arg0: String).void }
        def revoke_token(arg0); end

        sig { void }
        def invalidate_access_token; end

        sig { params(arg0: String).void }
        def invalidate_refused_token(arg0); end

        LOOPBACK_HOST = T.let(T.unsafe(nil), Regexp)
      end

      class OAuth2Token
        sig { returns(SecretString) }
        attr_reader :access_token

        sig { returns(T.nilable(SecretString)) }
        attr_reader :refresh_token

        sig { returns(T.nilable(Time)) }
        attr_reader :expires_at

        sig { returns(T::Array[String]) }
        attr_reader :scopes

        sig do
          params(
            access_token: SecretString,
            refresh_token: T.nilable(SecretString),
            expires_at: T.nilable(Time),
            scopes: T::Array[String]
          ).void
        end
        def initialize(access_token:, refresh_token: T.unsafe(nil), expires_at: T.unsafe(nil), scopes: T.unsafe(nil)); end

        sig { returns(String) }
        def inspect; end

        sig { returns(String) }
        def to_s; end
      end

      class OAuth2TokenManager
        EXPIRY_SAFETY_MARGIN_S = T.let(T.unsafe(nil), Integer)
        MAX_EXPIRES_IN_S = T.let(T.unsafe(nil), Integer)

        sig { params(api_client: T.nilable(ApiClient)).returns(T.nilable(ApiClient)) }
        attr_writer :api_client

        sig { returns(T.nilable(String)) }
        attr_reader :refresh_token

        sig { void }
        def initialize; end

        sig do
          params(
            arg0: String,
            arg1: T::Hash[String, String],
            arg2: T::Hash[String, String],
            refresh_url: T.nilable(String)
          ).returns(String)
        end
        def get_access_token(arg0, arg1, arg2 = T.unsafe(nil), refresh_url: T.unsafe(nil)); end

        sig do
          params(
            arg0: String,
            arg1: T::Hash[String, String],
            arg2: T::Hash[String, String],
            blk: T.nilable(T.proc.params(arg0: T.nilable(String)).void)
          ).returns(String)
        end
        def exchange(arg0, arg1, arg2 = T.unsafe(nil), &blk); end

        sig { params(arg0: String, arg1: T::Hash[String, String]).returns(String) }
        def post_form(arg0, arg1); end

        sig { params(arg0: T.untyped).returns(Integer) }
        def lifetime_seconds(arg0); end

        sig { params(arg0: String).void }
        def access_token=(arg0); end

        sig { params(arg0: T::Hash[String, String]).void }
        def token_params=(arg0); end

        sig { params(arg0: T.nilable(T.proc.params(arg0: OAuth2Token).returns(T.untyped))).void }
        def token_listener=(arg0); end

        sig { params(arg0: OAuth2Token).void }
        def restore_token(arg0); end

        sig { params(arg0: String, arg1: T::Hash[String, String], arg2: T::Hash[String, String]).void }
        def revoke_token(arg0, arg1, arg2 = T.unsafe(nil)); end

        sig { void }
        def invalidate_access_token; end

        sig { params(arg0: String).void }
        def invalidate_refused_token(arg0); end

        sig { params(arg0: T::Array[String]).returns(OAuth2TokenManager) }
        def for_scopes(arg0); end

        sig { void }
        def mark_exchanged; end

        sig { returns(T::Boolean) }
        def exchanged?; end

        sig { void }
        def stop; end

        sig { returns(String) }
        def inspect; end

        sig { returns(String) }
        def to_s; end
      end
    end
  end

  class Petstore
    sig { returns(Api::AdoptionsApi) }
    attr_reader :adoptions

    sig { returns(Api::DocumentsApi) }
    attr_reader :documents

    sig { returns(Api::HealthApi) }
    attr_reader :health

    sig { returns(Api::NoticesApi) }
    attr_reader :notices

    sig { returns(Api::PetApi) }
    attr_reader :pet

    sig { returns(Api::ProblemsApi) }
    attr_reader :problems

    sig { returns(Api::StoreApi) }
    attr_reader :store

    sig { returns(Api::TasksApi) }
    attr_reader :tasks

    sig do
      params(
        arg0: T.nilable(Auth::Authenticator),
        arg1: T.nilable(TransportOptions),
        pet_store_basic: T.nilable(Auth::Authenticator),
        admin_basic: T.nilable(Auth::Authenticator),
        archive_digest: T.nilable(Auth::Authenticator),
        pet_store_bearer: T.nilable(Auth::Authenticator),
        service_token: T.nilable(Auth::Authenticator),
        api_key_header: T.nilable(Auth::Authenticator),
        internal_api_key: T.nilable(Auth::Authenticator),
        api_key_query: T.nilable(Auth::Authenticator),
        session_cookie: T.nilable(Auth::Authenticator),
        api_key: T.nilable(Auth::Authenticator),
        machine_auth: T.nilable(Auth::Authenticator),
        legacy_auth: T.nilable(Auth::Authenticator),
        user_auth: T.nilable(Auth::Authenticator),
        browser_auth: T.nilable(Auth::Authenticator),
        device_auth: T.nilable(Auth::Authenticator),
        adoption_auth: T.nilable(Auth::Authenticator),
        pkce_auth: T.nilable(Auth::Authenticator),
        adoption_client_auth: T.nilable(Auth::Authenticator),
        sso_auth: T.nilable(Auth::Authenticator),
        partner_auth: T.nilable(Auth::Authenticator),
        call_hook: T.untyped,
        default_query_params: T::Hash[String, T.untyped],
        clock: T.untyped
      ).void
    end
    def initialize(arg0 = T.unsafe(nil), arg1 = T.unsafe(nil), pet_store_basic: T.unsafe(nil), admin_basic: T.unsafe(nil), archive_digest: T.unsafe(nil), pet_store_bearer: T.unsafe(nil), service_token: T.unsafe(nil), api_key_header: T.unsafe(nil), internal_api_key: T.unsafe(nil), api_key_query: T.unsafe(nil), session_cookie: T.unsafe(nil), api_key: T.unsafe(nil), machine_auth: T.unsafe(nil), legacy_auth: T.unsafe(nil), user_auth: T.unsafe(nil), browser_auth: T.unsafe(nil), device_auth: T.unsafe(nil), adoption_auth: T.unsafe(nil), pkce_auth: T.unsafe(nil), adoption_client_auth: T.unsafe(nil), sso_auth: T.unsafe(nil), partner_auth: T.unsafe(nil), call_hook: T.unsafe(nil), default_query_params: T.unsafe(nil), clock: T.unsafe(nil)); end

    sig { void }
    def close; end

    sig do
      params(
        arg0: T.any(String, Symbol),
        arg1: String,
        arg2: T.nilable(T::Hash[String, T.untyped]),
        arg3: T.nilable(T::Hash[String, String]),
        arg4: T.untyped,
        arg5: T.nilable(RequestOptions)
      ).returns(ApiResult[T.untyped])
    end
    def request(arg0, arg1, arg2 = T.unsafe(nil), arg3 = T.unsafe(nil), arg4 = T.unsafe(nil), arg5 = T.unsafe(nil)); end

    sig do
      params(
        arg0: String,
        arg1: T.nilable(String),
        arg2: T.nilable(TransportOptions),
        token_provider: T.nilable(T.proc.returns(String)),
        call_hook: T.untyped,
        default_query_params: T::Hash[String, T.untyped],
        clock: T.untyped
      ).returns(Petstore)
    end
    def self.with_token(arg0, arg1 = T.unsafe(nil), arg2 = T.unsafe(nil), token_provider: T.unsafe(nil), call_hook: T.unsafe(nil), default_query_params: T.unsafe(nil), clock: T.unsafe(nil)); end

    sig do
      params(
        arg0: Auth::Authenticator,
        arg1: T.nilable(TransportOptions),
        call_hook: T.untyped,
        default_query_params: T::Hash[String, T.untyped],
        clock: T.untyped
      ).returns(Petstore)
    end
    def self.with_authenticator(arg0, arg1 = T.unsafe(nil), call_hook: T.unsafe(nil), default_query_params: T.unsafe(nil), clock: T.unsafe(nil)); end
  end

  module Models
  end

  module Api
    class BaseApi
      STREAM_ERROR_BODY_LIMIT = T.let(T.unsafe(nil), Integer)
      # Sentinel marking an explicitly-unauthenticated (security:[]) operation.
      # A plain Object identity-compared against the per-call auth argument.
      NO_AUTH = T.let(T.unsafe(nil), Object)

      sig { returns(Configuration) }
      attr_reader :config

      sig do
        params(
          arg0: T.nilable(ApiClient),
          arg1: Configuration,
          arg2: T.nilable(Auth::Authenticator),
          arg3: T::Hash[String, Auth::Authenticator]
        ).void
      end
      def initialize(arg0 = T.unsafe(nil), arg1 = T.unsafe(nil), arg2 = T.unsafe(nil), arg3 = T.unsafe(nil)); end

      sig do
        params(
          arg0: T.any(String, Symbol),
          arg1: String,
          arg2: T.nilable(T::Hash[String, T.untyped]),
          arg3: T.nilable(T::Hash[String, String]),
          arg4: T.untyped,
          arg5: T.nilable(RequestOptions)
        ).returns(ApiResult[T.untyped])
      end
      def request(arg0, arg1, arg2 = T.unsafe(nil), arg3 = T.unsafe(nil), arg4 = T.unsafe(nil), arg5 = T.unsafe(nil)); end

      class CallDescription
        sig { returns([Symbol, String, T::Hash[String, T.untyped], T::Hash[String, String], T.untyped, T::Array[String], T.nilable(String)]) }
        attr_reader :arguments

        sig { returns(T.untyped) }
        attr_reader :auth

        sig { returns(T::Hash[Symbol, T.untyped]) }
        attr_reader :settings

        sig do
          params(
            arg0: [Symbol, String, T::Hash[String, T.untyped], T::Hash[String, String], T.untyped, T::Array[String], T.nilable(String)],
            arg1: T.untyped,
            arg2: T::Hash[Symbol, T.untyped]
          ).void
        end
        def initialize(arg0, arg1, arg2); end
      end

      class PreparedCall
        sig { returns(String) }
        attr_reader :url

        sig { returns(T::Hash[String, String]) }
        attr_reader :headers

        sig { returns(T.untyped) }
        attr_reader :auth

        sig { returns(T::Hash[String, String]) }
        attr_reader :own_headers

        sig { returns(T::Array[String]) }
        attr_reader :omitted

        sig { returns(T.nilable(String)) }
        attr_reader :merged_body

        sig { returns(T.nilable(String)) }
        attr_reader :attempt_header

        sig { returns(T.untyped) }
        attr_accessor :credentials

        sig { returns(T.nilable(ChallengedCall)) }
        attr_reader :challenged

        sig do
          params(
            arg0: String,
            arg1: T::Hash[String, String],
            arg2: T.untyped,
            arg3: T::Hash[String, String],
            arg4: T::Array[String],
            arg5: T.nilable(String),
            arg6: T.nilable(String),
            arg7: T.untyped,
            arg8: T.nilable(ChallengedCall)
          ).void
        end
        def initialize(arg0, arg1, arg2, arg3, arg4, arg5, arg6, arg7, arg8); end
      end

      class ChallengedCall < Data
        sig { returns(Auth::Authenticator) }
        attr_reader :configured

        sig { returns(Auth::ChallengeResponder) }
        attr_reader :responder

        sig { returns(T.nilable(Auth::Authenticator)) }
        attr_reader :given

        sig { returns(Integer) }
        attr_reader :runs

        sig do
          params(
            configured: Auth::Authenticator,
            responder: Auth::ChallengeResponder,
            given: T.nilable(Auth::Authenticator),
            runs: Integer
          ).returns(ChallengedCall)
        end
        def self.new(configured:, responder:, given:, runs:); end
      end

      RAW_QUERY_PATTERN = T.let(T.unsafe(nil), Regexp)
      REQUEST_METHODS = T.let(T.unsafe(nil), T::Array[String])
    end
  end
end

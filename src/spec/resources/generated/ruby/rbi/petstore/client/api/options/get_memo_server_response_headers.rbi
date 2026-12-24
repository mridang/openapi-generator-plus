# typed: true

module Petstore::Client
  module Api
    module Options
      # The response headers an operation declares, read in their declared
      # types; a header the response does not carry is nil. Instances are
      # frozen after construction, so only readers are exposed.
      class GetMemoServerResponseHeaders
        DECIMAL = T.let(T.unsafe(nil), Regexp)

        sig { returns(T.nilable(String)) }
        attr_reader :x_trace_id

        sig { params(x_trace_id: T.nilable(String)).void }
        def initialize(x_trace_id: T.unsafe(nil)); end

        sig { params(headers: T.any(ResponseHeaders, T::Hash[String, String])).returns(GetMemoServerResponseHeaders) }
        def self.from_headers(headers); end

        sig { params(headers: ResponseHeaders, name: String).returns(T.nilable(T::Array[String])) }
        def self.lines_of(headers, name); end

        sig { params(name: String, kind: String, parser: String, value: String).returns(T.untyped) }
        def self.parse_value(name, kind, parser, value); end

        sig { params(value: String, bound: Integer).returns(T.nilable(Integer)) }
        def self.parse_integer(value, bound); end

        sig { params(value: String).returns(T.nilable(Time)) }
        def self.parse_date_time(value); end
      end
    end
  end
end

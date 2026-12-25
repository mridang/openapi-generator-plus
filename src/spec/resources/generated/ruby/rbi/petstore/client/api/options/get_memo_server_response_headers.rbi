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
      end
    end
  end
end

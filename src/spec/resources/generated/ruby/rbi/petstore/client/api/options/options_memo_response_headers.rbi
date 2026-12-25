# typed: true

module Petstore::Client
  module Api
    module Options
      # The response headers an operation declares, read in their declared
      # types; a header the response does not carry is nil. Instances are
      # frozen after construction, so only readers are exposed.
      class OptionsMemoResponseHeaders
        DECIMAL = T.let(T.unsafe(nil), Regexp)

        sig { returns(T.nilable(String)) }
        attr_reader :allow

        sig { params(allow: T.nilable(String)).void }
        def initialize(allow: T.unsafe(nil)); end

        sig { params(headers: T.any(ResponseHeaders, T::Hash[String, String])).returns(OptionsMemoResponseHeaders) }
        def self.from_headers(headers); end
      end
    end
  end
end

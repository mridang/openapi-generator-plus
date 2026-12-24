# typed: true

module Petstore::Client
  module Api
    module Options
      # The response headers an operation declares, read in their declared
      # types; a header the response does not carry is nil. Instances are
      # frozen after construction, so only readers are exposed.
      class PatchMemoResponseHeaders
        DECIMAL = T.let(T.unsafe(nil), Regexp)

        sig { returns(T.nilable(Integer)) }
        attr_reader :x_revision

        sig { returns(T.nilable(T::Array[String])) }
        attr_reader :x_labels

        sig { returns(T.nilable(T::Boolean)) }
        attr_reader :x_archived

        sig { returns(T.nilable(Time)) }
        attr_reader :x_expires_at

        sig do
          params(
            x_revision: T.nilable(Integer),
            x_labels: T.nilable(T::Array[String]),
            x_archived: T.nilable(T::Boolean),
            x_expires_at: T.nilable(Time)
          ).void
        end
        def initialize(x_revision: T.unsafe(nil), x_labels: T.unsafe(nil), x_archived: T.unsafe(nil), x_expires_at: T.unsafe(nil)); end

        sig { params(headers: T.any(ResponseHeaders, T::Hash[String, String])).returns(PatchMemoResponseHeaders) }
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

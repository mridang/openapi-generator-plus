# typed: true

module Petstore::Client::Models
  module TracingConfiguration
    sig { returns(T::Array[Symbol]) }
    def self.openapi_one_of; end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.serialize_oneof(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(TracingConfiguration2)) }
    def self.as_tracing_configuration2(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.tracing_configuration2_variant?(arg0); end

    sig { params(arg0: TracingConfiguration2).returns(TracingConfiguration2) }
    def self.from_tracing_configuration2(arg0); end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.build(arg0); end
  end
end

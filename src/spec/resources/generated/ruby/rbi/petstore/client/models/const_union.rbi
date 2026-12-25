# typed: true

module Petstore::Client::Models
  module ConstUnion
    sig { returns(T::Array[Symbol]) }
    def self.openapi_one_of; end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.serialize_oneof(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(ConstChildA)) }
    def self.as_const_child_a(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.const_child_a_variant?(arg0); end

    sig { params(arg0: ConstChildA).returns(ConstChildA) }
    def self.from_const_child_a(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(ConstChildB)) }
    def self.as_const_child_b(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.const_child_b_variant?(arg0); end

    sig { params(arg0: ConstChildB).returns(ConstChildB) }
    def self.from_const_child_b(arg0); end

    sig { returns(Symbol) }
    def self.openapi_discriminator_name; end

    sig { returns(T::Hash[String, Symbol]) }
    def self.openapi_discriminator_mapping; end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.build(arg0); end
  end
end

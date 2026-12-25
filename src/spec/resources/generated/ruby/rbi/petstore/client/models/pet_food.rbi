# typed: true

module Petstore::Client::Models
  module PetFood
    sig { returns(T::Array[Symbol]) }
    def self.openapi_one_of; end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.serialize_oneof(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(DryFood)) }
    def self.as_dry_food(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.dry_food_variant?(arg0); end

    sig { params(arg0: DryFood).returns(DryFood) }
    def self.from_dry_food(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(WetFood)) }
    def self.as_wet_food(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.wet_food_variant?(arg0); end

    sig { params(arg0: WetFood).returns(WetFood) }
    def self.from_wet_food(arg0); end

    sig { returns(Symbol) }
    def self.openapi_discriminator_name; end

    sig { returns(T::Hash[String, Symbol]) }
    def self.openapi_discriminator_mapping; end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.build(arg0); end
  end
end

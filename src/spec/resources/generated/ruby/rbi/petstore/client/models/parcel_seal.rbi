# typed: true

module Petstore::Client::Models
  module ParcelSeal
    sig { returns(T::Array[Symbol]) }
    def self.openapi_one_of; end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.serialize_oneof(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(ParcelSealKeyed)) }
    def self.as_parcel_seal_keyed(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.parcel_seal_keyed_variant?(arg0); end

    sig { params(arg0: ParcelSealKeyed).returns(ParcelSealKeyed) }
    def self.from_parcel_seal_keyed(arg0); end

    sig { returns(Symbol) }
    def self.openapi_discriminator_name; end

    sig { returns(T::Hash[String, Symbol]) }
    def self.openapi_discriminator_mapping; end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.build(arg0); end
  end
end

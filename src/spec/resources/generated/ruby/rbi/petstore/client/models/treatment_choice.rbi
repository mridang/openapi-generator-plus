# typed: true

module Petstore::Client::Models
  module TreatmentChoice
    sig { returns(T::Array[Symbol]) }
    def self.openapi_one_of; end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.serialize_oneof(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(Medication)) }
    def self.as_medication(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.medication_variant?(arg0); end

    sig { params(arg0: Medication).returns(Medication) }
    def self.from_medication(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(Surgery)) }
    def self.as_surgery(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.surgery_variant?(arg0); end

    sig { params(arg0: Surgery).returns(Surgery) }
    def self.from_surgery(arg0); end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.build(arg0); end
  end
end

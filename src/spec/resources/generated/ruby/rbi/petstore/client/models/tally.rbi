# typed: true

module Petstore::Client::Models
  module Tally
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

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.build(arg0); end
  end
end

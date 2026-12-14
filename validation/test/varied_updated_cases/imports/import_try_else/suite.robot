*** Test Cases ***
Import Try Else
    TRY
        No Operation
    EXCEPT
        Fail    Unexpected error
    ELSE
        Import Resource    ${CURDIR}/assets/marker.resource
    END
    ${value}    Resource Marker
    Should Be Equal    ${value}    imported

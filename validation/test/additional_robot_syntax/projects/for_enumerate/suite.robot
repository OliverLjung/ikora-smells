*** Test Cases ***
Import for_enumerate
    FOR    ${i}    ${x}    IN ENUMERATE    one
        Import Resource    action.resource
    END
    ${result}=    Resource Marker
    Should Be Equal    ${result}    OK

*** Settings ***
Library    OperatingSystem
*** Test Cases ***
Import runtime_env_default
    ${path}=    Get Environment Variable    IKORA_MATRIX_PATH_ABSENT_442188    marker.resource
    Import Resource    ${path}
    ${value}=    Resource Marker
    Should Be Equal    ${value}    imported

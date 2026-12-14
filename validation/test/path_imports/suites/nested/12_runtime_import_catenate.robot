*** Settings ***

*** Test Cases ***
12_runtime_import_catenate
    ${path}    Catenate    SEPARATOR=/    ../../resources/deep    leaf.resource
    Import Resource    ${path}
    Path Target

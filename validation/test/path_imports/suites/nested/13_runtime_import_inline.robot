*** Settings ***

*** Test Cases ***
13_runtime_import_inline
    Import Resource    ${{'../../resources/deep/' + 'leaf.resource'}}
    Path Target

#!/usr/bin/env groovy
/*
The following variables are currently unavailable inside a Pipeline script:

NODE_LABELS
WORKSPACE
SCM-specific variables such as SVN_REVISION
*/

// Nodes
def build_node = 'efs'
String metrics_node = util.metrics_node

// Git - telematics-cm
def devel_branch = (params.DEVEL_BRANCH)? params.DEVEL_BRANCH:'jenkins_working'
def remote = 'buic-scm:p1/project/common/telematics-cm'
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'

// Metrics
def build_status = 'success'
def build_timeout_minutes = 25
def send_to = '07_WW_MG_TP_INT,07_ww_mg_tp_automata,xiang.qian'
def stash_name = 'build-properties'
def untracked_files = '0'

// Declare variables at global level
def checkout_to
def parsing_rule
def properties_file = "${env.JOB_BASE_NAME}.properties"
def workspace

/* Parser */
/* Disable unstable on warning parser,
 * If true, warning messages will avoid jenkins to do the verdict */
def unstableOnWarning = false
def job_results = 'success'

/* Set environment for all notes */
def env_list = [
/* From environment */
    "BUILD_LOG_URL=" + env.BUILD_URL,
    "BUILD_NUMBER=" + env.BUILD_NUMBER,
    "JENKINS_HOME=" + env.JENKINS_HOME,
    "JOB_BASE_NAME=" + env.JOB_BASE_NAME,
    "JOB_NAME=" + env.JOB_NAME,
/* From build parameters */
    "RELEASE_ID=" + params.RELEASE_ID,
    "BUILD_FILES_URL=" + params.BUILD_FILES_URL,
/* From gerrit trigger*/
    "GERRIT_BRANCH=" + params.GERRIT_BRANCH,
    "GERRIT_EVENT_TYPE=" + params.GERRIT_EVENT_TYPE,
    "GERRIT_CHANGE_ID=" + params.GERRIT_CHANGE_ID,
    "GERRIT_CHANGE_NUMBER=" + params.GERRIT_CHANGE_NUMBER,
    "GERRIT_CHANGE_OWNER_EMAIL=" + params.GERRIT_CHANGE_OWNER_EMAIL,
    "GERRIT_CHANGE_URL=" + params.GERRIT_CHANGE_URL,
    "GERRIT_PATCHSET_NUMBER=" + params.GERRIT_PATCHSET_NUMBER,
    "GERRIT_PATCHSET_REVISION=" + params.GERRIT_PATCHSET_REVISION,
    "GERRIT_PATCHSET_STATUS=" + params.GERRIT_PATCHSET_STATUS,
    "GERRIT_PATCHSET_UPLOADER_EMAIL=" + params.GERRIT_PATCHSET_UPLOADER_EMAIL,
    "GERRIT_PROJECT=" + params.GERRIT_PROJECT,
    "GERRIT_REFSPEC=" + params.GERRIT_REFSPEC,
    "SEND_TO=" + params.GERRIT_CHANGE_OWNER_EMAIL + "," + params.GERRIT_PATCHSET_UPLOADER_EMAIL + "," + send_to,
    "SEND_TO_MAINTAINERS=" + send_to,
/* From script */
    "BUILD_STATUS=" + build_status,
]

/* Main Execution */
/***********************************************/
stage_name = 'INIT'
/***********************************************/
stage("${stage_name}")
{
    node(metrics_node)
    {
        workspace = util.get_workspace()
        checkout_to = "${workspace}/.launchers"
        env_list = update_list("WORKSPACE=${workspace}", env_list)
        checkout([$class: 'GitSCM', branches: [[name: "${devel_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to}"]]])

        withEnv(env_list)
        {
                sh("python3 ${checkout_to}/gerrit_patchset_validator.py ${GERRIT_CHANGE_ID} init ${GERRIT_PATCHSET_REVISION} ${RELEASE_ID}")
                save_environment(workspace, properties_file, stash_name)
                currentBuild.description = "${env.GERRIT_PROJECT} ${GERRIT_BRANCH}"
        } /* withEnv */
    } /* metrics_node */
} /* stage */

node(build_node)
{
    /* WORKSPACE needs to be calculated for each node execution */
    workspace = util.get_workspace()
    checkout_to = "${workspace}/.launchers"
    env_list = update_list("WORKSPACE=${workspace}", env_list)
    checkout([$class: 'GitSCM', branches: [[name: "${devel_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to}"]]])

    /***********************************************/
    stage_name = 'Build'
    /***********************************************/
    if(currentBuild.result != 'FAILURE')
    {
        stage("${stage_name}")
        {
            env_list = update_environment(stash_name, properties_file, env_list)
            try {
               withEnv(env_list)
                  {
                     timestamps
                     {
                         timeout(build_timeout_minutes) {
                             sh("bash ${checkout_to}/linux/pipeline/HTP_MODEM_EFS_BUILD.sh")
                         }
                     } /* timestamp */
                  } /* withEnv BUILD*/
            } /* try */
            catch(Exception err)
            {
                echo err.toString()
                message = err.getMessage()
                if(message.endsWith("exit code 143")){
                    /* In case the patchset is aborted by a new execution, avoid set verdict  */
                    set_verdict='false'
                    echo "skipping set verdict due to abort signal: ${message}"
                }
                currentBuild.result = 'FAILURE'
                env_list.add('BUILD_STATUS=failed')
            } /* catch */
            finally{
                save_environment(workspace, properties_file, stash_name)
            }
        } /* stage */
    } /* check stage */
}  /* build_node */

node(metrics_node)
{
    /* WORKSPACE needs to be calculated for each node execution */
    workspace = util.get_workspace()
    env_list = update_list("WORKSPACE=${workspace}", env_list)
    checkout_to = "${workspace}/.launchers"
    build_status = (currentBuild.result == 'FAILURE') ? "failed" : "success"
    checkout([$class: 'GitSCM', branches: [[name: "${devel_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to}"]]])

    /***********************************************/
    stage_name = 'Review'
    /***********************************************/
    stage("${stage_name}")
    {
        env_list = update_environment(stash_name, properties_file, env_list)
        withEnv(env_list)
        {
            timestamps
            {
                sh("python3 ${checkout_to}/gerrit_efs_validator.py ${GERRIT_EVENT_TYPE} ${GERRIT_PATCHSET_REVISION} ${GERRIT_CHANGE_NUMBER} ${GERRIT_PATCHSET_NUMBER} ${GERRIT_BRANCH} ${BUILD_LOG_URL} ${INIT_LOG_URL} ${GERRIT_REFSPEC} ${RELEASE_ID}")
                save_environment(workspace, properties_file, stash_name)
                env_list = update_environment(stash_name, properties_file, env_list)
                currentBuild.description = "${env.GERRIT_PROJECT} ${env.GERRIT_BRANCH} ${env.GERRIT_PATCHSET_STATUS}"
                if(search_in_list("JOB_RESULTS=failed", env_list))
                {
                    currentBuild.result = 'FAILURE'
                }
            } /* timestamps */
        } /* withEnv */
    } /* stage */
} /* node */
/* End Main Execution */


/*
 * Method definition
 */
def update_list(String element, List env_list)
{
    // Scripts not permitted to use method java.util.List set
    // Scripts not permitted to use DefaultGroovyMethods each | eachWithIndex
    env_list_clone = []

    def found = false
    def element_key = element.tokenize('=').getAt(0)
    def element_value = element.tokenize('=').getAt(1)

    for (env in env_list)
    {
        def env_key = env.tokenize('=').getAt(0)
        def env_value = env.tokenize('=').getAt(1)

        if (!found && element_key == env_key )
        {
            found = true
            if(element_value != env_value)
            {
                print "INFO: overwriting list element ${env_key}"
                echo "'${env_value}' --> '${element_value}'"
                env_value = element_value
                // Scripts not permitted to use method java.util.Map remove
                //  properties_map.remove(element_key)
            }
        }
        env_list_clone.add("${env_key}=${env_value}")
    } /* for */

    if (!found ){
        echo "Add new element ${element}"
        env_list_clone.add(element)
    } /* if not updated  */

    echo env_list_clone.toString()
    return env_list_clone
} /* update_list */

def save_environment(String workspace, String properties_file, String stash_name)
{
    echo "save_environment ${properties_file} ${stash_name}"
    // This helps in case the workspace is different for the job
    // e.g: concurrent executions
    if(isUnix()){
        sh("[ -e ./${properties_file} ] || cp -vf ${workspace}/${properties_file} .")
    } else {
        bat("if not exist ${properties_file} copy ${workspace}\\${properties_file}")
    }
    echo "stash includes: ${properties_file}, name: stash_name"
    stash includes: "${properties_file}", name: stash_name
} /* save_environment */

/*
 * Merges the env_list with the contents of the un-stashed properties file
 */
def update_environment(String stash_name, String properties_file, ArrayList env_list)
{
    /* is there a way to get the un-stashed files in a String/List? */
    unstash "${stash_name}"

    /* parse a pseudo properties_map from a file */
    def properties = readFile("${properties_file}").tokenize()

    // Scripts not permitted to use method java.util.List set
    // Scripts not permitted to use DefaultGroovyMethods each | eachWithIndex
    env_list_clone = []

    /*
     * Update the values in the environment list with those present in the properties map
     */
    for (environment in env_list)
    {
        def environment_key = environment.tokenize('=').getAt(0)
        def environment_value = environment.tokenize('=').getAt(1)

        for (property in properties)
        {
            def property_key = property.tokenize('=').getAt(0)
            def property_value = property.tokenize('=').getAt(1)

            /* Check for null */
            property_value = property_value ? property_value : ' '

            if (environment_key == property_key && environment_value != property_value)
            {
                echo "INFO: overwriting property ${property_key}"
                echo "'${environment_value}' --> '${property_value}'"
                environment_value = property_value
                // Scripts not permitted to use method java.util.Map remove
                //  properties_map.remove(element_key)
            }
        } /* for properties_map */
        env_list_clone.add("${environment_key}=${environment_value}")
    } /* for env_list */

    /*
     * Now that all values in the environment_list were updated against the properties stored in the stash
     * we shall continue with the new values present on the properties list but not on the environment
     */
    for (property in properties)
    {
        def exists = false
        def property_key = property.tokenize('=').getAt(0)
        def property_value = property.tokenize('=').getAt(1)

        /* Check for null */
        property_value = property_value ? property_value : ' '

        for (environment in env_list)
        {
            def environment_key = environment.tokenize('=').getAt(0)

            /* mark tag as already present */
            if (property_key == environment_key)
            {
                /* TODO: add a break */
                exists = true
            }
        } /* for env_list */

        if (!exists)
        {
            echo "INFO: adding new environment value ${property_key}"
            env_list_clone.add("${property_key}=${property_value}")
        } /* if not updated  */
    } /* for properties_map */

    echo env_list_clone.toString()
    return env_list_clone
} /* update_environment  */

def search_in_list(String element, List env_list)
{
    for (env_elem in env_list)
    {
        if (element == env_elem)
        {
            return true
        }
    } /* for */

    return false
} /* search_in_list */
